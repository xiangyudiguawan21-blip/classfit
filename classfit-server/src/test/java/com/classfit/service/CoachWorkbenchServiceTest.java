package com.classfit.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.classfit.dto.CoachCheckinDTO;
import com.classfit.dto.PageQueryDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.result.PageResult;
import com.classfit.support.CheckinWindow;
import com.classfit.support.CoachAccess;
import com.classfit.vo.CoachCheckinVO;
import com.classfit.vo.CoachScheduleVO;
import com.classfit.vo.CoachStudentVO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CoachWorkbenchServiceTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 10, 19, 0, 0);

    @Mock private CoachAccess coachAccess;
    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private CoachWorkbenchMapper workbenchMapper;
    @Mock private BookingMapper bookingMapper;
    @Mock private UserMapper userMapper;
    @Mock private CourseMapper courseMapper;
    @Mock private OperationLogMapper operationLogMapper;
    @Mock private JdbcTemplate jdbcTemplate;

    private CoachWorkbenchService serviceAt(LocalDateTime shanghaiTime) {
        Instant instant = shanghaiTime.atZone(SHANGHAI).toInstant();
        return new CoachWorkbenchService(
                coachAccess, scheduleMapper, workbenchMapper, bookingMapper,
                userMapper, courseMapper, operationLogMapper, jdbcTemplate,
                Clock.fixed(instant, SHANGHAI)
        );
    }

    private Coach activeCoach() {
        Coach c = new Coach();
        c.setId(4001L);
        c.setUserId(1002L);
        c.setRealName("Leo");
        return c;
    }

    private CourseSchedule schedule() {
        CourseSchedule s = new CourseSchedule();
        s.setId(5001L);
        s.setCoachId(4001L);
        s.setCourseId(3001L);
        s.setStartTime(START);
        return s;
    }

    private Booking confirmedBooking(long userId) {
        Booking b = new Booking();
        b.setId(90001L);
        b.setUserId(userId);
        b.setScheduleId(5001L);
        b.setStatus(1);
        b.setCheckinCode("CHK12345");
        return b;
    }

    @Test
    void checkinWindowEndpointsMatchD8Specification() {
        assertEquals(LocalDateTime.of(2026, 12, 10, 18, 30, 0), CheckinWindow.opensAt(START));
        assertEquals(LocalDateTime.of(2026, 12, 10, 19, 30, 0), CheckinWindow.regularEndsAt(START));
        assertEquals(LocalDateTime.of(2026, 12, 11, 19, 30, 0), CheckinWindow.makeupEndsAt(START));
        assertEquals(START, CheckinWindow.noShowStartCutoff(LocalDateTime.of(2026, 12, 11, 19, 30, 0)));
    }

    @Test
    void regularCheckinWithinPlusMinus30MinutesSucceedsAndPublishesPoints() {
        CoachWorkbenchService svc = serviceAt(LocalDateTime.of(2026, 12, 10, 19, 30, 0)); // exact end of regular window
        when(coachAccess.currentCoach()).thenReturn(activeCoach());
        Booking b = confirmedBooking(1003L);
        when(bookingMapper.selectOne(any())).thenReturn(b, b);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule());
        when(jdbcTemplate.update(contains("UPDATE booking SET status = 3"), any(), eq(1), eq(""), eq(1002L), eq(10), eq(90001L)))
                .thenReturn(1);
        User student = new User();
        student.setNickname("张三");
        when(userMapper.selectById(1003L)).thenReturn(student);
        Course course = new Course();
        course.setName("燃脂搏击");
        when(courseMapper.selectById(3001L)).thenReturn(course);

        CoachCheckinDTO dto = new CoachCheckinDTO();
        dto.setCheckinCode("CHK12345");

        CoachCheckinVO vo = svc.checkin(dto);

        assertEquals(3, vo.status());
        assertEquals(1, vo.checkinType());
        assertEquals("", vo.checkinReason());
        assertEquals(10, vo.pointsEarned());
        verify(operationLogMapper, never()).insert(any());
        verify(jdbcTemplate).update(contains("INSERT INTO mq_outbox"), any(), any(), eq(CoachWorkbenchService.POINTS_EVENT),
                eq(CoachWorkbenchService.POINTS_EVENT), eq(90001L), eq("90001"), eq(10));
    }

    @Test
    void makeupCheckinRequiresNonBlankReasonAndWritesAuditLog() {
        // 1 second after regular window end -> makeup window (checkinType=2)
        CoachWorkbenchService svc = serviceAt(LocalDateTime.of(2026, 12, 10, 19, 30, 1));
        when(coachAccess.currentCoach()).thenReturn(activeCoach());
        Booking b = confirmedBooking(1003L);
        when(bookingMapper.selectOne(any())).thenReturn(b, b, b, b);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule());

        CoachCheckinDTO blankDto = new CoachCheckinDTO();
        blankDto.setBookingId(90001L);
        blankDto.setReason("   ");
        assertEquals(1003, assertThrows(BusinessException.class, () -> svc.checkin(blankDto)).getCode());

        // Now with valid reason
        when(jdbcTemplate.update(contains("UPDATE booking SET status = 3"), any(), eq(2), eq("现场弱网课后补录"), eq(1002L), eq(10), eq(90001L)))
                .thenReturn(1);
        CoachCheckinDTO validDto = new CoachCheckinDTO();
        validDto.setBookingId(90001L);
        validDto.setCheckinType(2);
        validDto.setReason("  现场弱网课后补录  ");

        CoachCheckinVO vo = svc.checkin(validDto);
        assertEquals(2, vo.checkinType());
        assertEquals("现场弱网课后补录", vo.checkinReason());

        ArgumentCaptor<OperationLog> logCap = ArgumentCaptor.forClass(OperationLog.class);
        verify(operationLogMapper).insert(logCap.capture());
        assertEquals("MAKEUP_CHECKIN", logCap.getValue().getAction());
        assertEquals("现场弱网课后补录", logCap.getValue().getDetail());
        assertEquals(1002L, logCap.getValue().getOperatorId());
    }

    @Test
    void rejectsOutsideWindowSelfCheckinDuplicateAndWrongStatus() {
        Coach coach = activeCoach();
        when(coachAccess.currentCoach()).thenReturn(coach);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule());

        // Self check-in (coach.userId == booking.userId) -> 1002
        Booking selfB = confirmedBooking(1002L);
        when(bookingMapper.selectOne(any())).thenReturn(selfB, selfB);
        CoachCheckinDTO dto = new CoachCheckinDTO();
        dto.setCheckinCode("CHK12345");
        assertEquals(1002, assertThrows(BusinessException.class,
                () -> serviceAt(LocalDateTime.of(2026, 12, 10, 18, 45, 0)).checkin(dto)).getCode());

        // Already checked in (status=3) -> 1203
        Booking doneB = confirmedBooking(1003L);
        doneB.setStatus(3);
        when(bookingMapper.selectOne(any())).thenReturn(doneB, doneB);
        assertEquals(1203, assertThrows(BusinessException.class,
                () -> serviceAt(LocalDateTime.of(2026, 12, 10, 18, 45, 0)).checkin(dto)).getCode());

        // Cancelled/no-show (status=4) -> 1405
        Booking noShow = confirmedBooking(1003L);
        noShow.setStatus(4);
        when(bookingMapper.selectOne(any())).thenReturn(noShow, noShow);
        assertEquals(1405, assertThrows(BusinessException.class,
                () -> serviceAt(LocalDateTime.of(2026, 12, 10, 18, 45, 0)).checkin(dto)).getCode());

        // Early by 1s (18:29:59) -> 1207
        Booking okB = confirmedBooking(1003L);
        when(bookingMapper.selectOne(any())).thenReturn(okB, okB);
        assertEquals(1207, assertThrows(BusinessException.class,
                () -> serviceAt(LocalDateTime.of(2026, 12, 10, 18, 29, 59)).checkin(dto)).getCode());

        // Late by 1s past 24h makeup deadline (next day 19:30:01) -> 1207
        when(bookingMapper.selectOne(any())).thenReturn(okB, okB);
        assertEquals(1207, assertThrows(BusinessException.class,
                () -> serviceAt(LocalDateTime.of(2026, 12, 11, 19, 30, 1)).checkin(dto)).getCode());
    }

    @Test
    void schedulesPopulatesCheckinWindowsAndStudentsValidatesStatusFilter() {
        CoachWorkbenchService svc = serviceAt(LocalDateTime.of(2026, 12, 10, 10, 0, 0));
        when(coachAccess.currentCoach()).thenReturn(activeCoach());
        CoachScheduleVO sVo = new CoachScheduleVO();
        sVo.setStartTime(START);
        Page<CoachScheduleVO> sPage = new Page<>(1, 10, 1);
        sPage.setRecords(List.of(sVo));
        when(workbenchMapper.schedules(any(), eq(4001L), any(), any())).thenReturn(sPage);

        PageQueryDTO pq = new PageQueryDTO();
        PageResult<CoachScheduleVO> schedules = svc.schedules(LocalDate.of(2026, 12, 10), pq);
        assertEquals(1, schedules.getRecords().size());
        assertEquals(CheckinWindow.opensAt(START), schedules.getRecords().get(0).getCheckinStartTime());
        assertEquals(CheckinWindow.makeupEndsAt(START), schedules.getRecords().get(0).getMakeupDeadline());

        when(scheduleMapper.selectById(5001L)).thenReturn(schedule());
        Page<CoachStudentVO> stPage = new Page<>(1, 10, 0);
        stPage.setRecords(List.of());
        when(workbenchMapper.students(any(), eq(5001L), eq(List.of(1, 3)))).thenReturn(stPage);
        assertNotNull(svc.students(5001L, "1,3", pq));

        // Invalid status filter -> 1003
        assertEquals(1003, assertThrows(BusinessException.class, () -> svc.students(5001L, "2", pq)).getCode());
    }
}
