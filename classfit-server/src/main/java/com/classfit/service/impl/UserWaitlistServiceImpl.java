package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.dto.WaitlistConfirmDTO;
import com.classfit.dto.WaitlistJoinDTO;
import com.classfit.dto.WaitlistListQueryDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.Waitlist;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.WaitlistMapper;
import com.classfit.result.PageResult;
import com.classfit.service.UserWaitlistService;
import com.classfit.support.BookingOrderPlacer;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import com.classfit.utils.PageUtil;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.WaitlistCancelVO;
import com.classfit.vo.WaitlistConfirmVO;
import com.classfit.vo.WaitlistJoinVO;
import com.classfit.vo.WaitlistPageVO;
import com.classfit.vo.WaitlistPositionVO;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserWaitlistServiceImpl implements UserWaitlistService {

    private final WaitlistMapper waitlistMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final ScheduleStockService scheduleStockService;
    private final WaitlistPromotionService waitlistPromotionService;
    private final BookingOrderPlacer bookingOrderPlacer;
    private final Clock clock;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WaitlistJoinVO join(WaitlistJoinDTO dto) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);

        CourseSchedule schedule = scheduleMapper.selectByIdForUpdate(dto.getScheduleId());
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        Integer status = schedule.getStatus();
        if (status == null || status == 3 || status == 4
                || (schedule.getEndTime() != null && !schedule.getEndTime().isAfter(now))) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (!schedule.getStartTime().isAfter(now)) {
            throw new BusinessException(1207, "该场次已结束或已取消");
        }
        if (isFrozen(userId, now)) {
            throw new BusinessException(1205, "账号因爽约被冻结");
        }
        // 已有有效预约则引导直接看预约
        Long booked = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM booking WHERE user_id = ? AND schedule_id = ? AND deleted = 0 " +
                        "AND status IN (0,1,3,4,5)", Long.class, userId, dto.getScheduleId());
        if (booked != null && booked > 0) {
            throw new BusinessException(1203, "您已预约该场次，请勿重复下单");
        }
        // 已约满才可候补（统一容量口径）
        int remaining = schedule.getCapacity()
                - (schedule.getBookedCount() == null ? 0 : schedule.getBookedCount())
                - activeHold(schedule.getId()) - groupLocked(schedule.getId());
        if (remaining > 0) {
            throw new BusinessException(1207, "当前场次仍有余量，请直接预约");
        }

        Waitlist waitlist = new Waitlist();
        waitlist.setUserId(userId);
        waitlist.setScheduleId(dto.getScheduleId());
        waitlist.setPosition(0);
        waitlist.setStatus(0);
        waitlist.setCreateTime(now);
        waitlist.setUpdateTime(now);
        try {
            waitlistMapper.insert(waitlist);
        } catch (DuplicateKeyException e) {
            throw new BusinessException(1301, "您已在该场次候补队列中");
        }

        String queueKey = RedisConstant.WAITLIST_QUEUE_KEY + dto.getScheduleId();
        stringRedisTemplate.opsForZSet()
                .add(queueKey, String.valueOf(waitlist.getId()), System.currentTimeMillis());
        jdbcTemplate.update(
                "UPDATE course_schedule SET waitlist_count = waitlist_count + 1 WHERE id = ?",
                dto.getScheduleId());

        Long rank = stringRedisTemplate.opsForZSet().rank(queueKey, String.valueOf(waitlist.getId()));
        WaitlistJoinVO vo = new WaitlistJoinVO();
        vo.setWaitlistId(String.valueOf(waitlist.getId()));
        vo.setScheduleId(String.valueOf(dto.getScheduleId()));
        vo.setPosition(rank == null ? 1 : (int) (rank + 1));
        vo.setWaitlistCount(countQueue(queueKey));
        vo.setStatus(0);
        vo.setExpireAt(null);
        vo.setCreateTime(now);
        return vo;
    }

    @Override
    public PageResult<WaitlistPageVO> my(WaitlistListQueryDTO dto) {
        Long userId = currentUserId();
        List<Integer> statusList = parseStatuses(dto.getStatus());
        Page<Waitlist> page = new Page<>(dto.getPage(), dto.getPageSize());
        LambdaQueryWrapper<Waitlist> wrapper = new LambdaQueryWrapper<Waitlist>()
                .eq(Waitlist::getUserId, userId);
        if (statusList != null) {
            wrapper.in(Waitlist::getStatus, statusList);
        }
        IPage<Waitlist> result = waitlistMapper.selectPage(page,
                wrapper.orderByDesc(Waitlist::getCreateTime));

        List<WaitlistPageVO> records = new ArrayList<>();
        for (Waitlist waitlist : result.getRecords()) {
            WaitlistPageVO vo = new WaitlistPageVO();
            vo.setId(String.valueOf(waitlist.getId()));
            vo.setScheduleId(String.valueOf(waitlist.getScheduleId()));
            vo.setStatus(waitlist.getStatus());
            vo.setExpireAt(waitlist.getExpireAt());
            vo.setConvertedBookingId(waitlist.getConvertedBookingId() == null
                    ? null : String.valueOf(waitlist.getConvertedBookingId()));
            vo.setCreateTime(waitlist.getCreateTime());
            CourseSchedule schedule = scheduleMapper.selectById(waitlist.getScheduleId());
            if (schedule != null) {
                vo.setStartTime(schedule.getStartTime());
                vo.setWaitlistCount(schedule.getWaitlistCount());
                vo.setCourseName(queryName("course", "name", "id", schedule.getCourseId()));
                vo.setCoachName(queryName("coach", "real_name", "id", schedule.getCoachId()));
                vo.setVenueName(queryName("venue", "name", "id", schedule.getVenueId()));
            }
            if (Integer.valueOf(0).equals(waitlist.getStatus())) {
                String queueKey = RedisConstant.WAITLIST_QUEUE_KEY + waitlist.getScheduleId();
                Long rank = stringRedisTemplate.opsForZSet()
                        .rank(queueKey, String.valueOf(waitlist.getId()));
                vo.setPosition(rank == null ? null : (int) (rank + 1));
            }
            records.add(vo);
        }
        return new PageResult<>((int) result.getTotal(), (int) result.getPages(), records);
    }

    @Override
    public WaitlistPositionVO position(Long scheduleId) {
        Long userId = currentUserId();
        CourseSchedule schedule = scheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        Waitlist waitlist = waitlistMapper.selectOne(
                new LambdaQueryWrapper<Waitlist>()
                        .eq(Waitlist::getUserId, userId)
                        .eq(Waitlist::getScheduleId, scheduleId)
                        .in(Waitlist::getStatus, 0, 1)
                        .isNull(Waitlist::getConvertedBookingId)
                        .orderByDesc(Waitlist::getId)
                        .last("LIMIT 1"));
        if (waitlist == null) {
            throw new BusinessException(1302, "您尚未加入该场次候补");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        WaitlistPositionVO vo = new WaitlistPositionVO();
        vo.setScheduleId(String.valueOf(scheduleId));
        vo.setWaitlistId(String.valueOf(waitlist.getId()));
        vo.setStatus(waitlist.getStatus());
        vo.setExpireAt(waitlist.getExpireAt());
        vo.setWaitlistCount(countQueue(RedisConstant.WAITLIST_QUEUE_KEY + scheduleId));
        Integer stock = scheduleStockService.read(scheduleId);
        vo.setRemain(stock != null ? stock
                : Math.max(schedule.getCapacity() - (schedule.getBookedCount() == null ? 0 : schedule.getBookedCount()), 0));
        if (Integer.valueOf(0).equals(waitlist.getStatus())) {
            String queueKey = RedisConstant.WAITLIST_QUEUE_KEY + scheduleId;
            Long rank = stringRedisTemplate.opsForZSet()
                    .rank(queueKey, String.valueOf(waitlist.getId()));
            vo.setPosition(rank == null ? null : (int) (rank + 1));
        }
        vo.setServerTime(now);
        vo.setUpdatedAt(now);
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WaitlistConfirmVO confirm(Long id, WaitlistConfirmDTO dto) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        Waitlist waitlist = waitlistMapper.selectById(id);
        if (waitlist == null) {
            throw new BusinessException(1302, "候补记录不存在或已失效");
        }
        if (!userId.equals(waitlist.getUserId())) {
            throw new BusinessException(1002, "无权操作该候补");
        }
        if (waitlist.getConvertedBookingId() != null) {
            throw new BusinessException(1203, "该候补已确认，请勿重复操作");
        }
        if (!Integer.valueOf(1).equals(waitlist.getStatus())) {
            throw new BusinessException(1302, "候补记录不存在或已失效");
        }
        if (waitlist.getExpireAt() == null || !now.isBefore(waitlist.getExpireAt())) {
            throw new BusinessException(1303, "递补确认已超时，名额已顺延");
        }

        // 转正落单：名额来自锁位，不再扣 Redis 公共库存；容量校验排除本笔锁位
        BookingCreateVO created = bookingOrderPlacer.place(
                userId, waitlist.getScheduleId(), dto.getCardId(), dto.getUserCouponId(),
                "", 1, null, false, id);

        jdbcTemplate.update(
                "UPDATE waitlist SET converted_booking_id = ? WHERE id = ?",
                Long.valueOf(created.getBookingId()), id);
        jdbcTemplate.update(
                "UPDATE course_schedule SET waitlist_count = GREATEST(waitlist_count - 1, 0) WHERE id = ?",
                waitlist.getScheduleId());

        WaitlistConfirmVO vo = new WaitlistConfirmVO();
        vo.setWaitlistId(String.valueOf(id));
        vo.setWaitlistStatus(1);
        vo.setBookingId(created.getBookingId());
        vo.setOrderNo(created.getOrderNo());
        vo.setBookingStatus(created.getStatus());
        vo.setPayAmount(created.getPayAmount());
        vo.setNeedPay(created.getNeedPay());
        vo.setPaymentOrderNo(created.getPaymentOrderNo());
        vo.setRemain(created.getRemain());
        vo.setExpireAt(waitlist.getExpireAt());
        vo.setConvertedAt(now);
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public WaitlistCancelVO cancel(Long id) {
        Long userId = currentUserId();
        LocalDateTime now = LocalDateTime.now(clock);
        Waitlist waitlist = waitlistMapper.selectById(id);
        if (waitlist == null || Integer.valueOf(2).equals(waitlist.getStatus())
                || Integer.valueOf(3).equals(waitlist.getStatus())) {
            throw new BusinessException(1302, "候补记录不存在或已失效");
        }
        if (!userId.equals(waitlist.getUserId())) {
            throw new BusinessException(1002, "无权操作该候补");
        }
        if (waitlist.getConvertedBookingId() != null) {
            throw new BusinessException(1405, "已生成正式预约，请前往我的预约取消");
        }

        boolean nextNotified = false;
        if (Integer.valueOf(0).equals(waitlist.getStatus())) {
            jdbcTemplate.update(
                    "UPDATE waitlist SET status = 2, cancel_time = ? WHERE id = ? AND status = 0",
                    now, id);
            stringRedisTemplate.opsForZSet().remove(
                    RedisConstant.WAITLIST_QUEUE_KEY + waitlist.getScheduleId(), String.valueOf(id));
            jdbcTemplate.update(
                    "UPDATE course_schedule SET waitlist_count = GREATEST(waitlist_count - 1, 0) WHERE id = ?",
                    waitlist.getScheduleId());
        } else {
            // 锁位期内主动放弃：释放锁位，顺延下一位或回补库存
            jdbcTemplate.update(
                    "UPDATE waitlist SET status = 2, cancel_time = ? WHERE id = ? AND status = 1",
                    now, id);
            jdbcTemplate.update(
                    "UPDATE course_schedule SET waitlist_count = GREATEST(waitlist_count - 1, 0) WHERE id = ?",
                    waitlist.getScheduleId());
            nextNotified = waitlistPromotionService.tryPromote(waitlist.getScheduleId());
            if (!nextNotified) {
                releaseStock(waitlist.getScheduleId());
            }
        }

        WaitlistCancelVO vo = new WaitlistCancelVO();
        vo.setWaitlistId(String.valueOf(id));
        vo.setStatus(2);
        vo.setCancelTime(now);
        vo.setNextWaitlistNotified(nextNotified);
        return vo;
    }

    private int activeHold(Long scheduleId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM waitlist WHERE schedule_id = ? AND deleted = 0 AND status = 1 " +
                        "AND converted_booking_id IS NULL AND expire_at > NOW()", Integer.class, scheduleId);
        return count == null ? 0 : count;
    }

    private int groupLocked(Long scheduleId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM group_buy_member m JOIN group_buy g ON m.group_id = g.id " +
                        "WHERE g.schedule_id = ? AND g.deleted = 0 AND g.status = 0 AND g.expire_time > NOW() " +
                        "AND m.deleted = 0 AND m.status = 0 AND m.booking_id IS NULL",
                Integer.class, scheduleId);
        return count == null ? 0 : count;
    }

    private void releaseStock(Long scheduleId) {
        CourseSchedule schedule = scheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            return;
        }
        int expected = Math.max(schedule.getCapacity()
                - (schedule.getBookedCount() == null ? 0 : schedule.getBookedCount())
                - activeHold(scheduleId) - groupLocked(scheduleId), 0);
        scheduleStockService.release(scheduleId, expected);
    }

    private int countQueue(String queueKey) {
        Long size = stringRedisTemplate.opsForZSet().size(queueKey);
        return size == null ? 0 : size.intValue();
    }

    private boolean isFrozen(Long userId, LocalDateTime now) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT freeze_until FROM user WHERE id = ? AND deleted = 0", userId);
        if (rows.isEmpty()) {
            return false;
        }
        java.sql.Timestamp ts = (java.sql.Timestamp) rows.get(0).get("freeze_until");
        LocalDateTime freezeUntil = ts == null ? null : ts.toLocalDateTime();
        return freezeUntil != null && freezeUntil.isAfter(now);
    }

    private List<Integer> parseStatuses(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        List<Integer> list = new ArrayList<>();
        for (String part : status.split(",")) {
            try {
                int value = Integer.parseInt(part.trim());
                if (value < 0 || value > 3) {
                    throw new NumberFormatException();
                }
                list.add(value);
            } catch (NumberFormatException e) {
                throw new BusinessException(1003, "候补状态不合法");
            }
        }
        return list;
    }

    private String queryName(String table, String column, String idColumn, Long id) {
        if (id == null) {
            return null;
        }
        List<String> names = jdbcTemplate.queryForList(
                "SELECT " + column + " FROM " + table + " WHERE " + idColumn + " = ? AND deleted = 0 LIMIT 1",
                String.class, id);
        return names.isEmpty() ? null : names.get(0);
    }

    private Long currentUserId() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        return userId;
    }
}
