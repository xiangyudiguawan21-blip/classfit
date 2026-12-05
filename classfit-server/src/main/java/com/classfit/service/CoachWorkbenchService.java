package com.classfit.service;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.context.BaseContext;
import com.classfit.dto.CoachCheckinDTO;
import com.classfit.dto.PageQueryDTO;
import com.classfit.entity.Booking;
import com.classfit.entity.Coach;
import com.classfit.entity.Course;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.OperationLog;
import com.classfit.entity.User;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.result.PageResult;
import com.classfit.utils.PageUtil;
import com.classfit.vo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CoachWorkbenchService {
    public static final String POINTS_EVENT = "booking.checkin.points";

    private static final int WINDOW_MINUTES = 30;
    private static final int MAKEUP_HOURS = 24;
    private static final int CHECKIN_POINTS = 10;

    private final CoachMapper coachMapper;
    private final CourseScheduleMapper scheduleMapper;
    private final CoachWorkbenchMapper workbenchMapper;
    private final BookingMapper bookingMapper;
    private final UserMapper userMapper;
    private final CourseMapper courseMapper;
    private final OperationLogMapper operationLogMapper;
    private final JdbcTemplate jdbcTemplate;
    private final Clock clock;

    public PageResult<CoachScheduleVO> schedules(LocalDate date, PageQueryDTO page) {
        Coach coach = currentCoach();
        LocalDate selected = date == null ? LocalDate.now(clock) : date;
        var schedules = workbenchMapper.schedules(new Page<>(page.getPage(), page.getPageSize()),
                coach.getId(), selected.atStartOfDay(), selected.plusDays(1).atStartOfDay());
        for (CoachScheduleVO schedule : schedules.getRecords()) {
            LocalDateTime start = schedule.getStartTime();
            schedule.setCheckinStartTime(start.minusMinutes(WINDOW_MINUTES));
            schedule.setRegularCheckinEndTime(start.plusMinutes(WINDOW_MINUTES));
            schedule.setMakeupDeadline(schedule.getRegularCheckinEndTime().plusHours(MAKEUP_HOURS));
        }
        return PageUtil.toPageResult(schedules);
    }

    public PageResult<CoachStudentVO> students(Long scheduleId, String status, PageQueryDTO page) {
        Coach coach = currentCoach();
        requireSchedule(scheduleMapper.selectById(scheduleId), coach, "无权查看该场次学员");
        List<Integer> statuses;
        try {
            statuses = status == null || status.isBlank() ? List.of(1, 3)
                    : Arrays.stream(status.split(",", -1)).map(String::strip).map(Integer::valueOf).toList();
        } catch (NumberFormatException ex) {
            throw new BusinessException(1003, "预约状态仅支持1、3、4");
        }
        if (!List.of(1, 3, 4).containsAll(statuses)) {
            throw new BusinessException(1003, "预约状态仅支持1、3、4");
        }
        return PageUtil.toPageResult(workbenchMapper.students(
                new Page<>(page.getPage(), page.getPageSize()), scheduleId, statuses));
    }

    @Transactional
    public CoachCheckinVO checkin(CoachCheckinDTO dto) {
        Coach coach = currentCoach();
        String code = dto.getCheckinCode();
        Long bookingId = dto.getBookingId();
        if (bookingId == null && (code == null || code.isBlank())) {
            throw invalidCredential();
        }
        Booking reference = bookingMapper.selectOne(Wrappers.<Booking>lambdaQuery()
                .eq(bookingId != null, Booking::getId, bookingId)
                .eq(code != null, Booking::getCheckinCode, code));
        if (reference == null || (dto.getScheduleId() != null
                && !dto.getScheduleId().equals(reference.getScheduleId()))) {
            throw invalidCredential();
        }

        // 与改期、取消使用相同的锁顺序，保证核销读取最新场次与预约状态。
        CourseSchedule schedule = scheduleMapper.selectByIdForUpdate(reference.getScheduleId());
        requireSchedule(schedule, coach, "仅本场授课教练可执行核销");
        Booking booking = bookingMapper.selectOne(Wrappers.<Booking>lambdaQuery()
                .eq(Booking::getId, reference.getId()).last("FOR UPDATE"));
        if (booking == null) {
            throw invalidCredential();
        }
        if (coach.getUserId().equals(booking.getUserId())) {
            throw new BusinessException(1002, "禁止教练核销本人预约订单");
        }
        if (booking.getStatus() == 3) {
            throw new BusinessException(1203, "该预约已核销，请勿重复操作");
        }
        if (booking.getStatus() != 1) {
            throw new BusinessException(1405, "当前预约状态不可核销");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime start = schedule.getStartTime();
        LocalDateTime regularEnd = start.plusMinutes(WINDOW_MINUTES);
        if (now.isBefore(start.minusMinutes(WINDOW_MINUTES)) || now.isAfter(regularEnd.plusHours(MAKEUP_HOURS))) {
            throw new BusinessException(1207, "不在核销有效时间窗口内");
        }
        int type = now.isAfter(regularEnd) ? 2 : 1;
        Integer requestedType = dto.getCheckinType();
        if (requestedType != null && requestedType != 1 && requestedType != 2) {
            throw new BusinessException(1003, "核销类型不合法");
        }
        if (requestedType != null && requestedType != type) {
            throw new BusinessException(1207, "不在核销有效时间窗口内");
        }
        if (type == 1 && (code == null || code.isBlank())) {
            throw invalidCredential();
        }
        String reason = type == 2 && dto.getReason() != null ? dto.getReason().strip() : "";
        if (type == 2 && reason.isEmpty()) {
            throw new BusinessException(1003, "异常补核销必须填写具体原因");
        }

        int updated = jdbcTemplate.update("""
                UPDATE booking SET status = 3, checkin_time = ?, checkin_type = ?, checkin_reason = ?,
                       checkin_by = ?, points_earned = ? WHERE id = ? AND status = 1 AND deleted = 0
                """, now, type, reason, coach.getUserId(), CHECKIN_POINTS, booking.getId());
        if (updated != 1) {
            throw new BusinessException(1405, "当前预约状态不可核销");
        }
        if (type == 2) {
            operationLogMapper.insert(OperationLog.builder()
                    .operatorId(coach.getUserId()).operatorRole(1).operatorName(coach.getRealName())
                    .action("MAKEUP_CHECKIN").targetType("booking").targetId(booking.getId())
                    .detail(reason).requestMethod("POST").requestPath("/coach/checkin").createTime(now).build());
        }
        jdbcTemplate.update("""
                INSERT INTO mq_outbox (id, event_id, topic, event_type, biz_type, biz_id, payload)
                VALUES (?, ?, ?, ?, 'booking', ?, JSON_OBJECT('bookingId', ?, 'points', ?))
                """, IdWorker.getId(), UUID.randomUUID().toString(), POINTS_EVENT, POINTS_EVENT,
                booking.getId(), booking.getId().toString(), CHECKIN_POINTS);

        User student = userMapper.selectById(booking.getUserId());
        Course course = courseMapper.selectById(schedule.getCourseId());
        return new CoachCheckinVO(booking.getId(), schedule.getId(), booking.getUserId(),
                student == null ? "" : student.getNickname(), 3, type, reason, now, coach.getUserId(),
                CHECKIN_POINTS, course == null ? "" : course.getName(), start);
    }

    private Coach currentCoach() {
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }
        User user = userMapper.selectById(userId);
        if (user == null || !Integer.valueOf(1).equals(user.getRole())) {
            throw new BusinessException(1002, "仅教练可访问");
        }
        Coach coach = coachMapper.selectOne(Wrappers.<Coach>lambdaQuery().eq(Coach::getUserId, userId));
        if (coach == null || !Integer.valueOf(1).equals(coach.getStatus())) {
            throw new BusinessException(1004, "教练已停用");
        }
        return coach;
    }

    private void requireSchedule(CourseSchedule schedule, Coach coach, String message) {
        if (schedule == null) {
            throw new BusinessException(1209, "场次不存在");
        }
        if (!coach.getId().equals(schedule.getCoachId())) {
            throw new BusinessException(1002, message);
        }
    }

    private BusinessException invalidCredential() {
        return new BusinessException(1003, "核销凭证无效，请核对后重试");
    }
}
