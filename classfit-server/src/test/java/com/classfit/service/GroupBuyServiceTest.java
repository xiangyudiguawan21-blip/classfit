package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.entity.Booking;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.PaymentOrder;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.mapper.GroupBuyStore.*;
import com.classfit.support.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class GroupBuyServiceTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
    private static final BigDecimal PRICE = new BigDecimal("40.00");
    private final GroupBuyStore groups = mock(GroupBuyStore.class);
    private final CourseScheduleMapper schedules = mock(CourseScheduleMapper.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ScheduleCapacity capacity = mock(ScheduleCapacity.class);
    private final ScheduleStockService stock = mock(ScheduleStockService.class);
    private final BookingOrderPlacer bookings = mock(BookingOrderPlacer.class);
    private final GroupBuyBenefits benefits = mock(GroupBuyBenefits.class);
    private final GroupBuyService service = new GroupBuyService(groups, mock(GroupBuyQueryMapper.class), schedules,
            mock(UserMapper.class), mock(PaymentOrderMapper.class), jdbc, capacity, stock,
            mock(WaitlistPromotionService.class), bookings, benefits, CLOCK);
    private final CourseSchedule schedule = new CourseSchedule();

    @BeforeEach void setup() {
        schedule.setId(20L); schedule.setStatus(1); schedule.setStartTime(NOW.plusHours(3));
        when(schedules.selectByIdForUpdate(20L)).thenReturn(schedule);
        BaseContext.setUserId(1L);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach void clean() {
        BaseContext.clear();
        TransactionSynchronizationManager.clearSynchronization();
    }

    private void group(LocalDateTime expires) {
        Group group = new Group(10L, 20L, 1L, PRICE, PRICE, 2, 2, 0, expires);
        when(groups.find(10L, false)).thenReturn(group);
        when(groups.find(10L, true)).thenReturn(group);
    }

    private Member member(long id, boolean paid, LocalDateTime expires) {
        return new Member(id, id, null, 0, NOW.minusMinutes(5), expires, id+100, "P-test-" + id,
                PRICE, paid ? 1 : 0, "", "fixture", "");
    }

    private PaymentOrder payment(long id) {
        var p = new PaymentOrder(); p.setId(id + 100); p.setUserId(id); p.setBizId(10L); return p;
    }

    @Test void firstPaymentDoesNotFormUntilEveryMemberHasPaid() {
        group(NOW.plusHours(1));
        var first = member(1, false, NOW.plusMinutes(10)); var second = member(2, false, NOW.plusMinutes(12));
        when(groups.members(10L)).thenReturn(List.of(first, second), List.of(member(1, true, NOW.plusMinutes(10)), second));
        when(jdbc.update(contains("UPDATE payment_order SET status = 1"), eq("test"), eq(NOW), eq(101L))).thenReturn(1);
        assertNull(service.confirmPayment(payment(1), "test").booking());
        verifyNoInteractions(bookings);
        verify(groups, never()).finish(anyLong(), anyInt(), any());
    }

    @Test void lastPaymentCreatesBothBookingsAndFormsGroup() {
        group(NOW.plusHours(1));
        var first = member(1, true, NOW.plusMinutes(10)); var second = member(2, false, NOW.plusMinutes(12));
        var paid = member(2, true, NOW.plusMinutes(12));
        when(groups.members(10L)).thenReturn(List.of(first, second), List.of(first, paid));
        when(jdbc.update(contains("UPDATE payment_order SET status = 1"), eq("test"), eq(NOW), eq(102L))).thenReturn(1);
        when(jdbc.update(contains("UPDATE course_schedule SET booked_count"), eq(2), eq(20L), eq(2))).thenReturn(1);
        when(benefits.reservation(any())).thenReturn(new GroupBuyBenefits.Reservation(null, null, null));
        Booking b1 = new Booking(); b1.setId(201L);
        Booking b2 = new Booking(); b2.setId(202L);
        when(bookings.confirmGroupBooking(eq(schedule), anyLong(), isNull(), isNull(), eq(PRICE), eq(PRICE), eq(NOW))).thenReturn(b1,b2);
        assertEquals(202L, service.confirmPayment(payment(2), "test").booking().getId());
        verify(groups).confirmMember(1L, 201L); verify(groups).confirmMember(2L, 202L);
        verify(groups).finish(10L, 1, NOW);
    }

    @Test void personalDeadlineExpiresOnlyUnpaidNonLeader() {
        group(NOW.plusHours(1));
        var leader = member(1,true,NOW.minusMinutes(1)); var other = member(2,false,NOW);
        when(groups.members(10L)).thenReturn(List.of(leader,other));
        service.expire(10L);
        verify(groups).removeMember(2L,2,NOW);
        verify(groups, never()).finish(anyLong(), anyInt(), any());
        verify(benefits).restore(other,NOW);
        verify(benefits, never()).refund(any(),any(),anyString());
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
        verify(stock).releaseGroupSeats(20L,0,1);
    }

    @Test void activityDeadlineRefundsPaidMemberAndClosesUnpaid() {
        group(NOW);
        var leader = member(1,true,NOW.minusMinutes(1)); var other = member(2,false,NOW.plusMinutes(2));
        when(groups.members(10L)).thenReturn(List.of(leader,other));
        service.expire(10L);
        verify(benefits).refund(eq(leader),eq(NOW),anyString());
        verify(groups).removeMember(1L,3,NOW); verify(groups).removeMember(2L,2,NOW);
        verify(groups).finish(10L,2,NOW);
    }

    @Test void detailKeepsTwoIndependentDeadlinesAndRejectsExpiredPayment() {
        group(NOW.plusHours(1));
        var expired = member(1,false,NOW.minusSeconds(1));
        when(groups.members(10L)).thenReturn(List.of(expired));
        when(groups.scheduleNames(20L)).thenReturn(new ScheduleNames("course","coach","venue",schedule.getStartTime()));
        var detail = service.detail(10L);
        assertEquals(NOW.plusHours(1),detail.expireTime());
        assertEquals(NOW.minusSeconds(1),detail.members().get(0).payExpireTime());
        assertEquals(1404, assertThrows(BusinessException.class, () -> service.confirmPayment(payment(1),"test")).getCode());
    }
}
