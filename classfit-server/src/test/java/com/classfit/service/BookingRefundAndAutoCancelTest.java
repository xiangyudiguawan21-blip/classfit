package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.dto.AdminBookingRefundDTO;
import com.classfit.dto.CoachStatusDTO;
import com.classfit.dto.CoachUpdateDTO;
import com.classfit.dto.VenueStatusDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.service.impl.CoachServiceImpl;
import com.classfit.service.impl.VenueServiceImpl;
import com.classfit.support.NotificationOutbox;
import com.classfit.support.ScheduleCancellationSupport;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import com.classfit.vo.AdminBookingRefundVO;
import com.classfit.vo.StatusChangeVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * 覆盖 BookingRefundService（场次取消退款、管理端售后退款、退款结算）
 * 以及 DEF-CF-005（场馆停业 / 教练停用两条入口自动取消场次并触发已付预约自动退款 + 重复触发幂等）。
 */
@ExtendWith(MockitoExtension.class)
class BookingRefundAndAutoCancelTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 16, 10, 0, 0);

    @Mock private BookingMapper bookings;
    @Mock private CourseScheduleMapper schedules;
    @Mock private PaymentOrderMapper payments;
    @Mock private RefundRecordMapper refunds;
    @Mock private DeductionRecordMapper deductions;
    @Mock private OperationLogMapper logs;
    @Mock private UserMapper users;
    @Mock private WaitlistPromotionService waitlist;
    @Mock private ScheduleStockService stock;
    @Mock private BookingRefundBenefits benefits;
    @Mock private JdbcTemplate jdbc;
    @Mock private NotificationOutbox notificationEvents;
    @Mock private GroupBuyService groupBuyService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private VenueMapper venueMapper;
    @Mock private CoachMapper coachMapper;

    private Clock clock;
    private BookingRefundService refundService;
    private ScheduleCancellationSupport cancellationSupport;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(NOW.atZone(SHANGHAI).toInstant(), SHANGHAI);
        refundService = new BookingRefundService(
                bookings, schedules, payments, refunds, deductions, logs, users,
                waitlist, stock, benefits, jdbc, clock, notificationEvents
        );
        cancellationSupport = new ScheduleCancellationSupport(
                schedules, groupBuyService, refundService, jdbc, redisTemplate, clock
        );
        BaseContext.setUserId(1001L);
    }

    @AfterEach
    void tearDown() {
        BaseContext.clear();
    }

    @Test
    void cancelScheduleCreatesFullRefundForPaidBookingAndCancelsUnpaid() {
        Booking paid = new Booking();
        paid.setId(901L);
        paid.setUserId(1003L);
        paid.setStatus(1);
        paid.setPayAmount(new BigDecimal("39.00"));

        Booking unpaid = new Booking();
        unpaid.setId(902L);
        unpaid.setUserId(1004L);
        unpaid.setStatus(0);
        unpaid.setPayAmount(new BigDecimal("39.00"));

        PaymentOrder paidOrder = new PaymentOrder();
        paidOrder.setId(701L);
        paidOrder.setUserId(1003L);
        paidOrder.setAmount(new BigDecimal("39.00"));
        paidOrder.setRefundAmount(BigDecimal.ZERO);
        paidOrder.setStatus(1);
        paidOrder.setChannel(1);

        PaymentOrder unpaidOrder = new PaymentOrder();
        unpaidOrder.setId(702L);
        unpaidOrder.setUserId(1004L);
        unpaidOrder.setStatus(0);

        when(jdbc.queryForList(contains("FROM booking"), eq(Long.class), eq(5001L))).thenReturn(List.of(901L, 902L));
        when(bookings.selectOne(any())).thenReturn(paid, unpaid);
        when(payments.findForBooking(901L, true)).thenReturn(paidOrder);
        when(payments.findForBooking(902L, true)).thenReturn(unpaidOrder);

        BookingRefundService.ScheduleCancellation res = refundService.cancelSchedule(5001L, "场馆停业自动取消", NOW);

        assertEquals(2, res.affectedBookings());
        assertEquals(new BigDecimal("39.00"), res.refundAmount());

        ArgumentCaptor<RefundRecord> refCap = ArgumentCaptor.forClass(RefundRecord.class);
        verify(refunds, times(1)).insert(refCap.capture());
        assertEquals(901L, refCap.getValue().getBookingId());
        assertEquals(new BigDecimal("39.00"), refCap.getValue().getAmount());
        assertEquals(0, refCap.getValue().getStatus());
        assertEquals("场馆停业自动取消", refCap.getValue().getReason());

        // Paid booking -> status 5 (refunding); unpaid booking -> status 2 (cancelled) + payment closed
        verify(jdbc).update(contains("UPDATE booking SET status = ?"), eq(5), eq(NOW), eq("场馆停业自动取消"), eq(901L));
        verify(jdbc).update(contains("UPDATE booking SET status = ?"), eq(2), eq(NOW), eq("场馆停业自动取消"), eq(902L));
        verify(jdbc).update(contains("UPDATE payment_order SET status = 2"), eq(NOW), eq(702L));
        verify(benefits).returnCredit(unpaid, NOW);
        verify(benefits).returnCoupon(unpaid, NOW);
        verify(jdbc).update(contains("UPDATE course_schedule SET booked_count"), eq(2), eq(5001L));
    }

    @Test
    void adminRefundApplyValidatesLimitsAndSettlesToRefunded() {
        Booking b = new Booking();
        b.setId(901L);
        b.setUserId(1003L);
        b.setScheduleId(5001L);
        b.setStatus(3);
        b.setPayAmount(new BigDecimal("42.00"));
        b.setCancelPenalty(BigDecimal.ZERO);
        b.setPointsEarned(10);

        PaymentOrder p = new PaymentOrder();
        p.setId(701L);
        p.setUserId(1003L);
        p.setAmount(new BigDecimal("42.00"));
        p.setRefundAmount(BigDecimal.ZERO);
        p.setStatus(1);
        p.setChannel(1);

        when(bookings.selectById(901L)).thenReturn(b);
        when(bookings.selectOne(any())).thenReturn(b);
        when(payments.findForBooking(901L, true)).thenReturn(p);
        User admin = new User();
        admin.setNickname("管理员");
        when(users.selectById(1001L)).thenReturn(admin);

        // Over limit -> 1003
        AdminBookingRefundDTO over = new AdminBookingRefundDTO();
        over.setAmount(new BigDecimal("42.01"));
        over.setReason("超额测试");
        assertEquals(1003, assertThrows(BusinessException.class, () -> refundService.apply(901L, over)).getCode());

        // Partial refund ¥12.34 succeeds
        AdminBookingRefundDTO partial = new AdminBookingRefundDTO();
        partial.setAmount(new BigDecimal("12.34"));
        partial.setReason("体验补偿部分退款");
        AdminBookingRefundVO vo = refundService.apply(901L, partial);

        assertEquals(new BigDecimal("12.34"), vo.refundAmount());
        assertEquals(5, vo.bookingStatus());
        assertEquals(0, vo.status());
        verify(refunds).insert(any(RefundRecord.class));
        verify(logs).insert(any(OperationLog.class));

        // Already refunding -> 1203
        b.setStatus(5);
        assertEquals(1203, assertThrows(BusinessException.class, () -> refundService.apply(901L, partial)).getCode());

        // Settle advances payment=3, refund=1, booking=6
        RefundRecord rec = new RefundRecord();
        rec.setId(8801L);
        rec.setRefundNo("R202612160001");
        rec.setBookingId(901L);
        rec.setPaymentOrderId(701L);
        rec.setUserId(1003L);
        rec.setAmount(new BigDecimal("12.34"));
        rec.setStatus(0);
        rec.setChannel(1);
        rec.setRemark(BookingRefundService.ADMIN_REFUND_MARKER + "11");
        b.setCancelSource(3);

        when(refunds.selectById(8801L)).thenReturn(rec);
        when(refunds.selectOne(any())).thenReturn(rec);
        when(jdbc.update(contains("UPDATE payment_order SET status = 3"),
                eq(new BigDecimal("12.34")), eq(701L), eq(1003L), eq(new BigDecimal("12.34")))).thenReturn(1);

        refundService.settle(8801L);

        verify(jdbc).update(contains("UPDATE refund_record SET status = 1"), eq(NOW), eq(8801L));
        verify(jdbc).update(contains("UPDATE booking SET status = 6"), eq(901L));
        verify(notificationEvents).refunded(1003L, 8801L, "R202612160001");
    }

    @Test
    void defCf005VenueClosureCancelsSchedulesTriggersAutoRefundAndIsIdempotentOnRepeat() {
        VenueServiceImpl venueService = new VenueServiceImpl(venueMapper, schedules, cancellationSupport);
        ReflectionTestUtils.setField(venueService, "baseMapper", venueMapper);

        Venue openVenue = new Venue();
        openVenue.setId(2001L);
        openVenue.setStatus(1);
        CourseSchedule s1 = new CourseSchedule();
        s1.setId(5011L);
        s1.setStatus(1); // 可约
        CourseSchedule s2 = new CourseSchedule();
        s2.setId(5012L);
        s2.setStatus(2); // 已约满（含已付预约）

        Booking paid1 = new Booking();
        paid1.setId(9101L);
        paid1.setUserId(1003L);
        paid1.setStatus(1);
        paid1.setPayAmount(new BigDecimal("39.00"));
        PaymentOrder pay1 = new PaymentOrder();
        pay1.setId(7101L);
        pay1.setUserId(1003L);
        pay1.setAmount(new BigDecimal("39.00"));
        pay1.setRefundAmount(BigDecimal.ZERO);
        pay1.setStatus(1);
        pay1.setChannel(1);

        when(venueMapper.selectById(2001L)).thenReturn(openVenue);
        when(schedules.selectList(any())).thenReturn(List.of(s1, s2));
        when(schedules.selectByIdForUpdate(5011L)).thenReturn(s1);
        when(schedules.selectByIdForUpdate(5012L)).thenReturn(s2);
        when(jdbc.update(contains("UPDATE course_schedule SET status = 4"), eq(5011L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE course_schedule SET status = 4"), eq(5012L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE waitlist SET status = 3"), eq(NOW), anyLong())).thenReturn(0);
        when(jdbc.update(contains("UPDATE course_schedule SET waitlist_count = 0"), anyLong())).thenReturn(1);
        when(jdbc.update(contains("UPDATE booking SET status = ?"), eq(5), eq(NOW), eq("场馆线路检修停业"), eq(9101L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE course_schedule SET booked_count"), eq(1), eq(5011L))).thenReturn(1);
        when(jdbc.queryForList(contains("FROM booking"), eq(Long.class), eq(5011L))).thenReturn(List.of(9101L));
        when(jdbc.queryForList(contains("FROM booking"), eq(Long.class), eq(5012L))).thenReturn(List.of());
        when(bookings.selectOne(any())).thenReturn(paid1);
        when(payments.findForBooking(9101L, true)).thenReturn(pay1);

        VenueStatusDTO dto = new VenueStatusDTO();
        dto.setId(2001L);
        dto.setStatus(0);
        dto.setReason("场馆线路检修停业");

        StatusChangeVO first = venueService.changeStatus(dto);

        assertEquals(0, first.getStatus());
        assertEquals(2, first.getAffectedSchedules());
        verify(groupBuyService).cancelForSchedule(5011L, NOW);
        verify(groupBuyService).cancelForSchedule(5012L, NOW);
        verify(redisTemplate).delete("schedule:stock:5011");
        verify(redisTemplate).delete("schedule:stock:5012");
        ArgumentCaptor<RefundRecord> refCap = ArgumentCaptor.forClass(RefundRecord.class);
        verify(refunds, times(1)).insert(refCap.capture());
        assertEquals(new BigDecimal("39.00"), refCap.getValue().getAmount());
        assertEquals("场馆线路检修停业", refCap.getValue().getReason());

        // 重复触发停业（当前场馆已停业 status=0）-> 幂等返回 affectedSchedules=0，绝不重复退款
        openVenue.setStatus(0);
        StatusChangeVO repeat = venueService.changeStatus(dto);
        assertEquals(0, repeat.getStatus());
        assertEquals(0, repeat.getAffectedSchedules());
        verify(refunds, times(1)).insert(any());
    }

    @Test
    void defCf005CoachDeactivationTriggersAutoRefundOnBothStatusAndEditEntriesAndIsIdempotent() {
        CoachServiceImpl coachService = new CoachServiceImpl(
                coachMapper, users, schedules, cancellationSupport, new BCryptPasswordEncoder()
        );
        ReflectionTestUtils.setField(coachService, "baseMapper", coachMapper);

        Coach activeCoach = new Coach();
        activeCoach.setId(4001L);
        activeCoach.setUserId(1002L);
        activeCoach.setStatus(1);

        CourseSchedule s1 = new CourseSchedule();
        s1.setId(5021L);
        s1.setStatus(1);
        // Also simulate an already-cancelled schedule returned in list -> must be skipped safely
        CourseSchedule alreadyCancelled = new CourseSchedule();
        alreadyCancelled.setId(5022L);
        alreadyCancelled.setStatus(4);

        Booking paid = new Booking();
        paid.setId(9201L);
        paid.setUserId(1003L);
        paid.setStatus(1);
        paid.setPayAmount(new BigDecimal("58.00"));
        PaymentOrder pay = new PaymentOrder();
        pay.setId(7201L);
        pay.setUserId(1003L);
        pay.setAmount(new BigDecimal("58.00"));
        pay.setRefundAmount(BigDecimal.ZERO);
        pay.setStatus(1);
        pay.setChannel(1);

        when(coachMapper.selectById(4001L)).thenReturn(activeCoach);
        when(schedules.selectList(any())).thenReturn(List.of(s1, alreadyCancelled));
        when(schedules.selectByIdForUpdate(5021L)).thenReturn(s1);
        when(schedules.selectByIdForUpdate(5022L)).thenReturn(alreadyCancelled);
        when(jdbc.update(contains("UPDATE course_schedule SET status = 4"), eq(5021L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE waitlist SET status = 3"), eq(NOW), anyLong())).thenReturn(0);
        when(jdbc.update(contains("UPDATE course_schedule SET waitlist_count = 0"), anyLong())).thenReturn(1);
        when(jdbc.update(contains("UPDATE booking SET status = ?"), eq(5), eq(NOW), eq("教练停用自动取消"), eq(9201L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE course_schedule SET booked_count"), eq(1), eq(5021L))).thenReturn(1);
        when(jdbc.queryForList(contains("FROM booking"), eq(Long.class), eq(5021L))).thenReturn(List.of(9201L));
        when(bookings.selectOne(any())).thenReturn(paid);
        when(payments.findForBooking(9201L, true)).thenReturn(pay);

        CoachStatusDTO dto = new CoachStatusDTO();
        dto.setId(4001L);
        dto.setStatus(0);
        // Blank reason -> defaults to "教练停用自动取消"
        dto.setReason("   ");

        StatusChangeVO vo = coachService.changeStatus(dto);
        assertEquals(0, vo.getStatus());
        assertEquals(1, vo.getAffectedSchedules());

        ArgumentCaptor<RefundRecord> refCap = ArgumentCaptor.forClass(RefundRecord.class);
        verify(refunds, times(1)).insert(refCap.capture());
        assertEquals(new BigDecimal("58.00"), refCap.getValue().getAmount());
        assertEquals("教练停用自动取消", refCap.getValue().getReason());
        verify(redisTemplate).delete("schedule:stock:5021");
        verify(redisTemplate, never()).delete("schedule:stock:5022");

        // Repeat changeStatus(0) -> idempotent
        activeCoach.setStatus(0);
        StatusChangeVO repeat = coachService.changeStatus(dto);
        assertEquals(0, repeat.getAffectedSchedules());
        verify(refunds, times(1)).insert(any());

        // Entry 2: updateCoach with status 1 -> 0 also triggers schedule cancellation & refund
        activeCoach.setStatus(1);
        when(users.selectById(1002L)).thenReturn(null);
        when(schedules.selectList(any())).thenReturn(List.of(s1));
        when(jdbc.queryForList(contains("FROM booking"), eq(Long.class), eq(5021L))).thenReturn(List.of());

        CoachUpdateDTO upd = new CoachUpdateDTO();
        upd.setId(4001L);
        upd.setStatus(0);
        coachService.updateCoach(upd);
        verify(groupBuyService, times(2)).cancelForSchedule(5021L, NOW);
    }
}
