package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.dto.SchedulePageQueryDTO;
import com.classfit.dto.ScheduleSaveDTO;
import com.classfit.dto.ScheduleStatusDTO;
import com.classfit.dto.ScheduleUpdateDTO;
import com.classfit.mapper.*;
import com.classfit.service.GroupBuyService;
import com.classfit.service.BookingRefundService;
import com.classfit.service.ScheduleService;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.NotificationOutbox;
import com.classfit.vo.SchedulePageVO;
import com.classfit.vo.ScheduleSaveVO;
import com.classfit.vo.ScheduleStatusVO;
import com.classfit.vo.ScheduleUpdateVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

@Service
@RequiredArgsConstructor
@Slf4j
public class ScheduleServiceImpl extends ServiceImpl<CourseScheduleMapper, CourseSchedule> implements ScheduleService {

    private final CourseScheduleMapper scheduleMapper;
    private final VenueMapper venueMapper;
    private final CourseMapper courseMapper;
    private final CoachMapper coachMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final BookingRefundService refunds;
    private final OperationLogMapper operationLogs;
    private final Clock clock;
    private final GroupBuyStore groupStore;
    private final GroupBuyService groupBuy;
    private final ScheduleCapacity scheduleCapacity;
    private final NotificationOutbox notifications;

    private record PendingBooking(long id, long userId, LocalDateTime deadline) {}

    /**
     * 分页查询场次/排课（4.5.1）：日期跨度不得超过 31 天
     */
    public PageResult<SchedulePageVO> pageQuery(SchedulePageQueryDTO dto) {
        if (dto.getStartDate() != null && dto.getEndDate() != null) {
            if (dto.getEndDate().isBefore(dto.getStartDate())) {
                throw new BusinessException(1003, "结束日期不能早于开始日期");
            }
            if (ChronoUnit.DAYS.between(dto.getStartDate(), dto.getEndDate()) > 30) {
                throw new BusinessException(1003, "查询日期跨度过大（最多31天）");
            }
        }
        Page<SchedulePageVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<SchedulePageVO> result = scheduleMapper.selectSchedulePage(page, dto);
        return PageUtil.toPageResult(result);
    }

    /**
     * 新增场次/排课（4.5.2）：
     * 创建后若 saleTime<=now 或 status=1，立即置可约并预热 Redis 库存
     */
    @Transactional(rollbackFor = Exception.class)
    public ScheduleSaveVO saveSchedule(ScheduleSaveDTO dto) {
        // 1. 基本校验
        validateScheduleForCreate(dto);
        if (dto.getStatus() != null && dto.getStatus() != 0 && dto.getStatus() != 1) {
            throw new BusinessException(1003, "初始状态仅支持 0 未开售或 1 可约");
        }

        CourseSchedule schedule = new CourseSchedule();
        BeanUtils.copyProperties(dto, schedule);

        schedule.setBookedCount(0);
        schedule.setWaitlistCount(0);
        schedule.setStatus(dto.getStatus() == null ? 0 : dto.getStatus());

        this.save(schedule);

        // 2. 立即开售：初始化 Redis 库存为 capacity（新场次无预约）
        boolean redisStockInit = false;
        if (schedule.getStatus() == 1 || !schedule.getSaleTime().isAfter(LocalDateTime.now(clock))) {
            schedule.setStatus(1);
            CourseSchedule update = new CourseSchedule();
            update.setId(schedule.getId());
            update.setStatus(1);
            this.updateById(update);
            stringRedisTemplate.opsForValue().set(
                    RedisConstant.SCHEDULE_STOCK_KEY + schedule.getId(),
                    String.valueOf(schedule.getCapacity())
            );
            redisStockInit = true;
        }

        ScheduleSaveVO vo = new ScheduleSaveVO();
        vo.setId(String.valueOf(schedule.getId()));
        vo.setStatus(schedule.getStatus()); // 返回最终生效状态
        vo.setSaleTime(schedule.getSaleTime());
        vo.setCapacity(schedule.getCapacity());
        vo.setPrice(schedule.getPrice());
        vo.setRedisStockInit(redisStockInit);
        return vo;
    }

    /**
     * 修改场次/排课（4.5.3）：字段可选、未传保持原值；版本乐观锁；
     * 不允许通过编辑变更 status / venueId / courseId；容量不得小于已约人数；容量变更后同步 Redis 库存
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ScheduleUpdateVO updateSchedule(ScheduleUpdateDTO dto) {
        CourseSchedule exist = scheduleMapper.selectByIdForUpdate(dto.getId());
        if (exist == null) throw new BusinessException(1003, "场次不存在");
        if (exist.getStatus() == 3 || exist.getStatus() == 4) throw new BusinessException(1405, "场次已结束或取消，不可修改");

        LocalDateTime now = LocalDateTime.now(clock);
        if (!exist.getStartTime().isAfter(now)) throw new BusinessException(1405, "场次已开始，不可修改");

        // 合并"未传保持原值"
        LocalDateTime startTime = dto.getStartTime() != null ? dto.getStartTime() : exist.getStartTime();
        LocalDateTime endTime = dto.getEndTime() != null ? dto.getEndTime() : exist.getEndTime();
        LocalDateTime saleTime = dto.getSaleTime() != null ? dto.getSaleTime() : exist.getSaleTime();
        Long coachId = dto.getCoachId() != null ? dto.getCoachId() : exist.getCoachId();
        Integer capacity = dto.getCapacity() != null ? dto.getCapacity() : exist.getCapacity();
        BigDecimal price = dto.getPrice() != null ? dto.getPrice() : exist.getPrice();

        // 校验
        validateTimeOrder(startTime, endTime, saleTime, now);
        validateCapacityPrice(capacity, price);
        if (capacity < exist.getBookedCount()) {
            throw new BusinessException(1003, "容量不能小于已预约人数 " + exist.getBookedCount());
        }
        int reserved = exist.getCapacity() - scheduleCapacity.available(exist, now);
        if (dto.getCapacity() != null && capacity < reserved) {
            throw new BusinessException(1003, "容量不能小于已有预约、候补和拼团占用人数 " + reserved);
        }

        boolean coachChanged = dto.getCoachId() != null && !dto.getCoachId().equals(exist.getCoachId());
        boolean timeChanged = !startTime.equals(exist.getStartTime()) || !endTime.equals(exist.getEndTime());
        if (coachChanged) {
            Coach coach = coachMapper.selectById(coachId);
            if (coach == null || coach.getStatus() == 0) throw new BusinessException(1003, "教练不存在或已停用");
        }
        if (coachChanged || timeChanged) {
            checkCoachConflict(coachId, startTime, endTime, dto.getId());
        }

        // 仅复制允许编辑的字段（严禁 status / venueId / courseId 旁路变更）
        CourseSchedule update = new CourseSchedule();
        update.setId(dto.getId());
        update.setVersion(dto.getVersion());
        if (dto.getCapacity() != null) update.setCapacity(dto.getCapacity());
        if (dto.getPrice() != null) update.setPrice(dto.getPrice());
        if (dto.getStartTime() != null) update.setStartTime(dto.getStartTime());
        if (dto.getEndTime() != null) update.setEndTime(dto.getEndTime());
        if (dto.getSaleTime() != null) update.setSaleTime(dto.getSaleTime());
        if (dto.getCoachId() != null) update.setCoachId(dto.getCoachId());

        boolean success = this.updateById(update);
        if (!success) throw new BusinessException(1208, "场次已被其他管理员修改，请刷新后重试");
        boolean rescheduled = !startTime.equals(exist.getStartTime());
        int affected = 0;
        int tightened = 0;
        if (rescheduled) {
            var pending = jdbcTemplate.query("""
                    SELECT id, user_id, COALESCE(pay_expire_time, LEAST(DATE_ADD(create_time, INTERVAL 15 MINUTE), ?))
                    FROM booking WHERE schedule_id = ? AND status = 0 AND deleted = 0 ORDER BY id FOR UPDATE
                    """, (rs, i) -> new PendingBooking(rs.getLong(1), rs.getLong(2),
                    rs.getObject(3, LocalDateTime.class)), exist.getStartTime(), exist.getId());
            affected = pending.size();
            for (var booking : pending) {
                // 同时固化历史空值，避免推后场次时兜底计算改变已有支付窗口。
                LocalDateTime deadline = booking.deadline().isAfter(startTime) ? startTime : booking.deadline();
                jdbcTemplate.update("""
                        UPDATE booking SET pay_expire_time = ? WHERE id = ? AND status = 0
                          AND (pay_expire_time IS NULL OR pay_expire_time > ?)
                        """, deadline, booking.id(), deadline);
                if (deadline.isBefore(booking.deadline())) {
                    tightened++;
                    notifications.paymentDeadlineChanged(booking.userId(), booking.id(), deadline);
                }
            }
            operationLogs.insert(OperationLog.builder().operatorId(BaseContext.getUserId()).operatorRole(2)
                    .operatorName("admin").action("SCHEDULE_RESCHEDULE").targetType("schedule").targetId(exist.getId())
                    .detail("原开课时间 %s，新开课时间 %s，待支付 %d 笔，收紧 %d 笔"
                            .formatted(exist.getStartTime(), startTime, affected, tightened))
                    .requestPath("/admin/schedule").requestMethod("PUT").createTime(now).build());
        }
        if (startTime.isBefore(exist.getStartTime())) {
            groupStore.tightenDeadlines(dto.getId(), startTime.minusMinutes(30));
        }

        // 场次库存还须扣除候补锁位与拼团预锁位
        boolean capacityChanged = dto.getCapacity() != null && !dto.getCapacity().equals(exist.getCapacity());
        int remain = Math.max(capacity - reserved, 0);
        boolean synced = false;
        if (capacityChanged && (exist.getStatus() == 1 || exist.getStatus() == 2)) {
            stringRedisTemplate.opsForValue().set(
                    RedisConstant.SCHEDULE_STOCK_KEY + dto.getId(), String.valueOf(remain));
            synced = true;
        }

        ScheduleUpdateVO vo = new ScheduleUpdateVO();
        vo.setId(String.valueOf(exist.getId()));
        vo.setVersion(exist.getVersion() + 1);
        vo.setCapacity(capacity);
        vo.setRemain(remain);
        vo.setRedisStockSynced(synced);
        vo.setRescheduled(rescheduled);
        if (rescheduled) {
            vo.setOldStartTime(exist.getStartTime());
            vo.setNewStartTime(startTime);
            vo.setAffectedPendingBookings(affected);
            vo.setTightenedBookings(tightened);
        }
        return vo;
    }

    /**
     * 修改场次状态（4.5.4）：仅支持 1 恢复可约 / 4 取消；
     * 取消时清空 Redis 库存、候补置 3 已过期、预约按系统取消处理（有实付的置 5 退款中并触发退款）；
     * 恢复可约仅允许原状态 4 且未到开课时间
     */
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public ScheduleStatusVO changeStatus(ScheduleStatusDTO dto) {
        if (dto.getStatus() != 1 && dto.getStatus() != 4) {
            throw new BusinessException(1003, "仅支持恢复可约或取消场次");
        }
        CourseSchedule schedule = scheduleMapper.selectByIdForUpdate(dto.getId());
        if (schedule == null) throw new BusinessException(1003, "场次不存在");

        ScheduleStatusVO vo = new ScheduleStatusVO();
        vo.setId(String.valueOf(schedule.getId()));
        vo.setStatus(schedule.getStatus());
        vo.setVersion(schedule.getVersion());
        vo.setAffectedBookings(0);
        vo.setAffectedWaitlists(0);
        vo.setRefundAmount(BigDecimal.ZERO);

        // 幂等：目标状态与当前一致直接返回
        if (schedule.getStatus().equals(dto.getStatus())) {
            return vo;
        }

        LocalDateTime now = LocalDateTime.now(clock);

        if (dto.getStatus() == 4) {
            // ---- 取消场次 ----
            if (schedule.getStatus() == 3) throw new BusinessException(1405, "场次已结束，不可变更");
            if (dto.getReason() == null || dto.getReason().trim().isEmpty()) {
                throw new BusinessException(1003, "取消场次必须填写原因");
            }
            String reason = dto.getReason().trim();

            CourseSchedule update = new CourseSchedule();
            update.setId(dto.getId());
            update.setVersion(dto.getVersion());
            update.setStatus(4);
            boolean success = this.updateById(update);
            if (!success) throw new BusinessException(1208, "场次已被其他管理员修改，请刷新后重试");
            BigDecimal groupRefund = groupBuy.cancelForSchedule(dto.getId(), now);

            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + dto.getId());
                    } catch (RuntimeException e) {
                        log.warn("取消场次后清理库存缓存失败 scheduleId={}", dto.getId(), e);
                    }
                }
            });

            // 候补全部置 3 已过期
            int affectedWaitlists = jdbcTemplate.update(
                    "UPDATE waitlist SET status = 3, cancel_time = ? WHERE schedule_id = ? AND status IN (0,1) AND deleted = 0",
                    now, dto.getId());
            jdbcTemplate.update(
                    "UPDATE course_schedule SET waitlist_count = 0 WHERE id = ?", dto.getId());

            // 预约按系统取消处理（平台责任免责，违约金 0）。
            var cancelled = refunds.cancelSchedule(dto.getId(), reason, now);
            operationLogs.insert(OperationLog.builder().operatorId(BaseContext.getUserId()).operatorRole(2)
                    .operatorName("admin").action("SCHEDULE_CANCEL").targetType("schedule").targetId(dto.getId())
                    .detail(reason).requestPath("/admin/schedule/status").requestMethod("PUT").createTime(now).build());

            vo.setStatus(4);
            vo.setVersion(schedule.getVersion() + 1);
            vo.setAffectedBookings(cancelled.affectedBookings());
            vo.setAffectedWaitlists(affectedWaitlists);
            vo.setRefundAmount(groupRefund.add(cancelled.refundAmount()));
            return vo;
        }

        // ---- 恢复可约 ----
        if (schedule.getStatus() != 4) {
            throw new BusinessException(1003, "仅已取消场次可恢复可约");
        }
        if (!schedule.getStartTime().isAfter(now)) {
            throw new BusinessException(1405, "场次已开始，不可恢复");
        }

        CourseSchedule update = new CourseSchedule();
        update.setId(dto.getId());
        update.setVersion(dto.getVersion());
        update.setStatus(1);
        boolean success = this.updateById(update);
        if (!success) throw new BusinessException(1208, "场次已被其他管理员修改，请刷新后重试");

        int remain = Math.max(schedule.getCapacity() - schedule.getBookedCount(), 0);
        stringRedisTemplate.opsForValue().set(
                RedisConstant.SCHEDULE_STOCK_KEY + dto.getId(), String.valueOf(remain));

        vo.setStatus(1);
        vo.setVersion(schedule.getVersion() + 1);
        return vo;
    }

    /**
     * 新增校验：时间关系 + 场馆营业 + 课程上架且过审 + 教练在岗与冲突 + 容量价格
     */
    private void validateScheduleForCreate(ScheduleSaveDTO dto) {
        LocalDateTime now = LocalDateTime.now(clock);
        validateTimeOrder(dto.getStartTime(), dto.getEndTime(), dto.getSaleTime(), now);
        validateCapacityPrice(dto.getCapacity(), dto.getPrice());

        Venue venue = venueMapper.selectById(dto.getVenueId());
        if (venue == null || venue.getStatus() == 0) throw new BusinessException(1003, "场馆不存在或已停业");

        Course course = courseMapper.selectById(dto.getCourseId());
        if (course == null || course.getStatus() == 0 || course.getAuditStatus() != 2) {
            throw new BusinessException(1602, "课程未通过审核或已下架，无法排期");
        }

        Coach coach = coachMapper.selectById(dto.getCoachId());
        if (coach == null || coach.getStatus() == 0) throw new BusinessException(1003, "教练不存在或已停用");

        checkCoachConflict(dto.getCoachId(), dto.getStartTime(), dto.getEndTime(), null);
    }

    private void validateTimeOrder(LocalDateTime startTime, LocalDateTime endTime,
                                   LocalDateTime saleTime, LocalDateTime now) {
        if (!endTime.isAfter(startTime)) throw new BusinessException(1003, "下课时间必须晚于开课时间");
        if (saleTime.isAfter(startTime)) throw new BusinessException(1003, "开售时间必须早于开课时间");
        if (!startTime.isAfter(now)) throw new BusinessException(1003, "开课时间必须晚于当前时间");
    }

    private void validateCapacityPrice(Integer capacity, BigDecimal price) {
        if (capacity == null || capacity < 1 || capacity > 200) {
            throw new BusinessException(1003, "容量需在1~200之间");
        }
        if (price == null || price.signum() < 0) {
            throw new BusinessException(1003, "价格不能为负");
        }
    }

    /**
     * 教练时间冲突校验：未开售、可约、已约满场次占用时间
     */
    private void checkCoachConflict(Long coachId, LocalDateTime startTime, LocalDateTime endTime, Long excludeId) {
        LambdaQueryWrapper<CourseSchedule> wrapper = new LambdaQueryWrapper<CourseSchedule>()
                .eq(CourseSchedule::getCoachId, coachId)
                .in(CourseSchedule::getStatus, 0, 1, 2)
                .and(w -> w.lt(CourseSchedule::getStartTime, endTime)
                        .gt(CourseSchedule::getEndTime, startTime));
        if (excludeId != null) {
            wrapper.ne(CourseSchedule::getId, excludeId);
        }
        if (this.count(wrapper) > 0) {
            throw new BusinessException(1003, "该教练在此时间段已有排课");
        }
    }
}
