package com.classfit.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.constant.RedisConstant;
import com.classfit.dto.OnsaleQueryDTO;
import com.classfit.dto.ScheduleListQueryDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.result.PageResult;
import com.classfit.service.UserScheduleService;
import com.classfit.support.AuthHelper;
import com.classfit.utils.PageUtil;
import com.classfit.vo.AvailabilityVO;
import com.classfit.vo.OnsaleListVO;
import com.classfit.vo.ScheduleDetailVO;
import com.classfit.vo.ScheduleListVO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigInteger;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserScheduleServiceImpl implements UserScheduleService {

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final CourseScheduleMapper scheduleMapper;
    private final StringRedisTemplate stringRedisTemplate;
    private final JdbcTemplate jdbcTemplate;
    private final AuthHelper authHelper;
    private final Clock clock;

    @Override
    public PageResult<ScheduleListVO> page(ScheduleListQueryDTO dto) {
        // 兼容调用方把未选择的 ID 传成 0（文档要求空筛选应省略，不传 0）
        if (dto.getVenueId() != null && dto.getVenueId() == 0) {
            dto.setVenueId(null);
        }
        if (dto.getCourseId() != null && dto.getCourseId() == 0) {
            dto.setCourseId(null);
        }
        if (dto.getCoachId() != null && dto.getCoachId() == 0) {
            dto.setCoachId(null);
        }
        if (dto.getVenueId() == null && dto.getCourseId() == null) {
            throw new BusinessException(1003, "请至少指定场馆或课程");
        }
        // 文档 3.3.1：date 与 startDate/endDate 互斥，date 优先
        if (dto.getDate() != null) {
            dto.setStartDate(null);
            dto.setEndDate(null);
        }
        if (dto.getStartDate() != null && dto.getEndDate() != null) {
            if (dto.getEndDate().isBefore(dto.getStartDate())) {
                throw new BusinessException(1003, "结束日期不能早于开始日期");
            }
            if (ChronoUnit.DAYS.between(dto.getStartDate(), dto.getEndDate()) > 30) {
                throw new BusinessException(1003, "查询日期跨度过大");
            }
        }

        Page<ScheduleListVO> page = new Page<>(dto.getPage(), dto.getPageSize());
        IPage<ScheduleListVO> result = scheduleMapper.selectScheduleList(page, dto);
        List<ScheduleListVO> records = result.getRecords();
        records.forEach(record -> record.setRemain(remain(
                Long.valueOf(record.getId()), record.getCapacity(), record.getBookedCount())));
        fillMyBookingStatus(records);
        return PageUtil.toPageResult(result);
    }

    @Override
    public OnsaleListVO onsale(OnsaleQueryDTO dto) {
        int limit = dto.getLimit() == null ? 10 : dto.getLimit();
        if (limit < 1) {
            limit = 1;
        }
        if (limit > 50) {
            throw new BusinessException(1003, "返回条数不能超过 50");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        StringBuilder where = new StringBuilder(
                " FROM course_schedule cs JOIN course c ON cs.course_id = c.id AND c.deleted = 0" +
                        " LEFT JOIN coach co ON cs.coach_id = co.id AND co.deleted = 0" +
                        " LEFT JOIN venue v ON cs.venue_id = v.id AND v.deleted = 0" +
                        " WHERE cs.deleted = 0 AND cs.status = 0 AND cs.sale_time > NOW()" +
                        " AND c.status = 1 AND c.audit_status = 2");
        List<Object> args = new ArrayList<>();
        if (dto.getVenueId() != null) {
            where.append(" AND cs.venue_id = ?");
            args.add(dto.getVenueId());
        }
        if (dto.getDate() != null) {
            where.append(" AND DATE(cs.sale_time) = ?");
            args.add(dto.getDate());
        }
        if (dto.getType() != null) {
            if (dto.getType() < 1 || dto.getType() > 7) {
                throw new BusinessException(1003, "课程类型不合法");
            }
            where.append(" AND c.type = ?");
            args.add(dto.getType());
        }

        Integer total = jdbcTemplate.queryForObject("SELECT COUNT(*)" + where, Integer.class, args.toArray());
        int offset = dto.getPage() != null && dto.getPage() > 1 ? (dto.getPage() - 1) * limit : 0;

        List<Object> listArgs = new ArrayList<>(args);
        listArgs.add(limit);
        listArgs.add(offset);
        List<OnsaleListVO.Item> items = jdbcTemplate.query(
                "SELECT cs.id, c.name AS courseName, c.type AS courseType, co.real_name AS coachName," +
                        " v.name AS venueName, cs.start_time, cs.sale_time, cs.capacity, cs.price, cs.status" +
                        where + " ORDER BY cs.sale_time ASC LIMIT ? OFFSET ?",
                listArgs.toArray(),
                (rs, i) -> {
                    OnsaleListVO.Item item = new OnsaleListVO.Item();
                    item.setId(String.valueOf(rs.getLong("id")));
                    item.setCourseName(rs.getString("courseName"));
                    item.setCourseType(rs.getInt("courseType"));
                    item.setCoachName(rs.getString("coachName"));
                    item.setVenueName(rs.getString("venueName"));
                    LocalDateTime startTime = toLocal(rs.getTimestamp("start_time"));
                    LocalDateTime saleTime = toLocal(rs.getTimestamp("sale_time"));
                    item.setStartTime(startTime);
                    item.setSaleTime(saleTime);
                    item.setCountdownSeconds(BigInteger.valueOf(saleTime == null
                            ? 0L : Math.max(Duration.between(now, saleTime).getSeconds(), 0L)));
                    item.setCapacity(rs.getInt("capacity"));
                    item.setPrice(rs.getBigDecimal("price"));
                    item.setStatus(rs.getInt("status"));
                    return item;
                });

        OnsaleListVO vo = new OnsaleListVO();
        vo.setServerTime(now.format(FMT));
        vo.setTimestamp(BigInteger.valueOf(Instant.now(clock).toEpochMilli()));
        vo.setTotal(total == null ? 0 : total);
        vo.setList(items);
        return vo;
    }

    @Override
    public ScheduleDetailVO detail(Long id) {
        LocalDateTime now = LocalDateTime.now(clock);
        ScheduleDetailVO vo = jdbcTemplate.query(
                "SELECT cs.id, cs.venue_id, v.name AS venue_name, v.address AS venue_address," +
                        " cs.course_id, c.name AS course_name, c.type AS course_type, c.difficulty," +
                        " c.duration_minutes, cs.coach_id, co.real_name AS coach_name, co.avatar_url AS coach_avatar," +
                        " cs.start_time, cs.end_time, cs.sale_time, cs.capacity, cs.booked_count," +
                        " cs.waitlist_count, cs.price, cs.status" +
                        " FROM course_schedule cs" +
                        " JOIN course c ON cs.course_id = c.id AND c.deleted = 0" +
                        " LEFT JOIN venue v ON cs.venue_id = v.id AND v.deleted = 0" +
                        " LEFT JOIN coach co ON cs.coach_id = co.id AND co.deleted = 0" +
                        " WHERE cs.id = ? AND cs.deleted = 0",
                ps -> ps.setLong(1, id),
                rs -> {
                    if (!rs.next()) {
                        return null;
                    }
                    ScheduleDetailVO detail = new ScheduleDetailVO();
                    detail.setId(String.valueOf(rs.getLong("id")));
                    detail.setVenueId(String.valueOf(rs.getLong("venue_id")));
                    detail.setVenueName(rs.getString("venue_name"));
                    detail.setVenueAddress(rs.getString("venue_address"));
                    detail.setCourseId(String.valueOf(rs.getLong("course_id")));
                    detail.setCourseName(rs.getString("course_name"));
                    detail.setCourseType(rs.getInt("course_type"));
                    detail.setDifficulty(rs.getInt("difficulty"));
                    detail.setDurationMinutes(rs.getInt("duration_minutes"));
                    detail.setCoachId(String.valueOf(rs.getLong("coach_id")));
                    detail.setCoachName(rs.getString("coach_name"));
                    detail.setCoachAvatar(rs.getString("coach_avatar"));
                    detail.setStartTime(toLocal(rs.getTimestamp("start_time")));
                    detail.setEndTime(toLocal(rs.getTimestamp("end_time")));
                    detail.setSaleTime(toLocal(rs.getTimestamp("sale_time")));
                    detail.setCapacity(rs.getInt("capacity"));
                    detail.setBookedCount(rs.getInt("booked_count"));
                    detail.setWaitlistCount(rs.getInt("waitlist_count"));
                    detail.setPrice(rs.getBigDecimal("price"));
                    detail.setStatus(rs.getInt("status"));
                    return detail;
                });
        if (vo == null) {
            throw new BusinessException(1209, "场次不存在或已下架");
        }
        vo.setRemain(remain(id, vo.getCapacity(), vo.getBookedCount()));
        vo.setServerTime(now);

        Long userId = authHelper.optionalMpUserId();
        if (userId != null) {
            Map<String, Object> booking = latestBooking(userId, id);
            if (booking != null) {
                vo.setMyBookingStatus(((Number) booking.get("status")).intValue());
            }
            Map<String, Object> waitlist = latestWaitlist(userId, id);
            if (waitlist != null) {
                vo.setMyWaitlistStatus(((Number) waitlist.get("status")).intValue());
            }
        }
        return vo;
    }

    @Override
    public AvailabilityVO availability(Long id) {
        CourseSchedule schedule = scheduleMapper.selectById(id);
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (schedule.getStatus() != null && (schedule.getStatus() == 3 || schedule.getStatus() == 4)) {
            throw new BusinessException(1207, "该场次已结束");
        }

        int remain = remain(id, schedule.getCapacity(), schedule.getBookedCount());
        AvailabilityVO vo = new AvailabilityVO();
        vo.setScheduleId(String.valueOf(schedule.getId()));
        vo.setStatus(schedule.getStatus());
        vo.setCapacity(schedule.getCapacity());
        vo.setBookedCount(schedule.getBookedCount());
        vo.setRemain(remain);
        vo.setWaitlistCount(schedule.getWaitlistCount());
        vo.setSaleTime(schedule.getSaleTime());
        vo.setServerTime(now);

        boolean canBook = true;
        String reason = null;
        if (schedule.getStatus() == null || schedule.getStatus() == 0) {
            canBook = false;
            reason = "NOT_ONSALE";
        } else if (schedule.getStatus() == 2) {
            canBook = false;
            reason = "SOLD_OUT";
        } else if (schedule.getStatus() == 1) {
            if (schedule.getSaleTime() != null && now.isBefore(schedule.getSaleTime())) {
                canBook = false;
                reason = "NOT_ONSALE";
            } else if (remain <= 0) {
                canBook = false;
                reason = "SOLD_OUT";
            }
        }

        Long userId = authHelper.optionalMpUserId();
        if (canBook && userId != null && isFrozen(userId, now)) {
            canBook = false;
            reason = "FROZEN";
        }
        if (userId != null) {
            Map<String, Object> booking = latestBooking(userId, id);
            if (booking != null) {
                vo.setMyBookingId(String.valueOf(((Number) booking.get("id")).longValue()));
            }
            Map<String, Object> waitlist = latestWaitlist(userId, id);
            if (waitlist != null) {
                vo.setMyWaitlistId(String.valueOf(((Number) waitlist.get("id")).longValue()));
                vo.setWaitlistExpireAt(toLocal((Timestamp) waitlist.get("expire_at")));
                vo.setMyPosition(queryPosition(id, userId,
                        ((Number) waitlist.get("id")).longValue()));
            }
        }
        vo.setCanBook(canBook);
        vo.setReason(reason);
        return vo;
    }

    private void fillMyBookingStatus(List<ScheduleListVO> records) {
        Long userId = authHelper.optionalMpUserId();
        if (userId == null || records.isEmpty()) {
            return;
        }
        String placeholders = records.stream().map(r -> "?").collect(Collectors.joining(","));
        Object[] args = new Object[records.size() + 1];
        args[0] = userId;
        for (int i = 0; i < records.size(); i++) {
            args[i + 1] = Long.valueOf(records.get(i).getId());
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT schedule_id, status FROM booking WHERE user_id = ? AND deleted = 0" +
                        " AND schedule_id IN (" + placeholders + ") ORDER BY id DESC", args);
        Map<Long, Integer> statusMap = new HashMap<>();
        for (Map<String, Object> row : rows) {
            statusMap.putIfAbsent(((Number) row.get("schedule_id")).longValue(),
                    ((Number) row.get("status")).intValue());
        }
        records.forEach(record -> record.setMyBookingStatus(statusMap.get(Long.valueOf(record.getId()))));
    }

    private Map<String, Object> latestBooking(Long userId, Long scheduleId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, status FROM booking WHERE user_id = ? AND schedule_id = ?" +
                        " AND deleted = 0 ORDER BY id DESC LIMIT 1", userId, scheduleId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Map<String, Object> latestWaitlist(Long userId, Long scheduleId) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, status, expire_at FROM waitlist WHERE user_id = ? AND schedule_id = ?" +
                        " AND deleted = 0 ORDER BY id DESC LIMIT 1", userId, scheduleId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private Integer queryPosition(Long scheduleId, Long userId, Long waitlistId) {
        String queueKey = RedisConstant.WAITLIST_QUEUE_KEY + scheduleId;
        Long rank = stringRedisTemplate.opsForZSet().rank(queueKey, String.valueOf(userId));
        if (rank == null) {
            rank = stringRedisTemplate.opsForZSet().rank(queueKey, String.valueOf(waitlistId));
        }
        return rank == null ? null : (int) (rank + 1);
    }

    private boolean isFrozen(Long userId, LocalDateTime now) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT freeze_until FROM user WHERE id = ? AND deleted = 0", userId);
        if (rows.isEmpty()) {
            return false;
        }
        LocalDateTime freezeUntil = toLocal((Timestamp) rows.get(0).get("freeze_until"));
        return freezeUntil != null && freezeUntil.isAfter(now);
    }

    private int remain(Long scheduleId, Integer capacity, Integer bookedCount) {
        String stock = stringRedisTemplate.opsForValue().get(RedisConstant.SCHEDULE_STOCK_KEY + scheduleId);
        if (stock != null) {
            try {
                return Integer.parseInt(stock);
            } catch (NumberFormatException ignored) {
                // fall through
            }
        }
        int cap = capacity == null ? 0 : capacity;
        int booked = bookedCount == null ? 0 : bookedCount;
        return Math.max(cap - booked, 0);
    }

    private LocalDateTime toLocal(Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toLocalDateTime();
    }
}
