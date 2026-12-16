package com.classfit.service.impl;

import com.classfit.context.BaseContext;
import com.classfit.dto.MockPayDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.service.GroupBuyService;
import com.classfit.support.NotificationOutbox;
import com.classfit.support.ScheduleStockService;
import com.classfit.vo.MockPayVO;
import com.classfit.vo.PaymentOrderVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserPaymentServiceImplTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Mock private PaymentOrderMapper paymentOrderMapper;
    @Mock private BookingMapper bookingMapper;
    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private MembershipCardMapper membershipCardMapper;
    @Mock private DeductionRecordMapper deductionRecordMapper;
    @Mock private RefundRecordMapper refundRecordMapper;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private ScheduleStockService scheduleStockService;
    @Mock private NotificationOutbox notificationEvents;
    @Mock private GroupBuyService groups;

    private UserPaymentServiceImpl service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-09T13:10:00Z"), SHANGHAI); // 21:10:00
        service = new UserPaymentServiceImpl(
                paymentOrderMapper, bookingMapper, scheduleMapper, membershipCardMapper,
                deductionRecordMapper, refundRecordMapper, jdbcTemplate, scheduleStockService,
                clock, notificationEvents, groups
        );
        BaseContext.setUserId(1003L);
    }

    @AfterEach
    void tearDown() {
        BaseContext.clear();
    }

    private PaymentOrder pendingBookingOrder() {
        PaymentOrder o = new PaymentOrder();
        o.setId(70001L);
        o.setOrderNo("P202612092057290001");
        o.setUserId(1003L);
        o.setBizType(2);
        o.setBizId(90001L);
        o.setAmount(new BigDecimal("49.00"));
        o.setChannel(1);
        o.setStatus(0);
        o.setCreateTime(LocalDateTime.of(2026, 12, 9, 20, 57, 29));
        return o;
    }

    @Test
    void mockPaySucceedsBeforePayExpireTime() {
        PaymentOrder order = pendingBookingOrder();
        Booking booking = new Booking();
        booking.setId(90001L);
        booking.setUserId(1003L);
        booking.setScheduleId(5001L);
        booking.setStatus(0);
        booking.setPayExpireTime(LocalDateTime.of(2026, 12, 9, 21, 12, 29));
        CourseSchedule schedule = new CourseSchedule();
        schedule.setId(5001L);
        schedule.setStartTime(LocalDateTime.of(2026, 12, 10, 19, 0, 0));

        when(paymentOrderMapper.selectOne(any())).thenReturn(order);
        when(bookingMapper.selectOne(any())).thenReturn(booking);
        when(jdbcTemplate.update(contains("UPDATE booking SET status = 1"), eq(90001L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE payment_order SET status = 1"), anyString(), any(), eq(70001L))).thenReturn(1);
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);

        MockPayDTO dto = new MockPayDTO();
        dto.setOrderNo(order.getOrderNo());
        dto.setChannel(1);

        MockPayVO vo = service.mockPay(dto);

        assertEquals(1, vo.getStatus());
        assertEquals(1, vo.getBookingStatus());
        assertEquals("90001", vo.getBookingId());
        verify(notificationEvents).bookingConfirmed(1003L, 90001L, schedule.getStartTime());
    }

    @Test
    void mockPayRejectsExpiredBookingAtOrAfterDeadline() {
        PaymentOrder order = pendingBookingOrder();
        Booking booking = new Booking();
        booking.setId(90001L);
        booking.setUserId(1003L);
        booking.setStatus(0);
        // Exactly at now (21:10:00) -> !now.isBefore(expireTime) => 1404
        booking.setPayExpireTime(LocalDateTime.of(2026, 12, 9, 21, 10, 0));

        when(paymentOrderMapper.selectOne(any())).thenReturn(order);
        when(bookingMapper.selectOne(any())).thenReturn(booking);

        MockPayDTO dto = new MockPayDTO();
        dto.setOrderNo(order.getOrderNo());
        dto.setChannel(1);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.mockPay(dto));
        assertEquals(1404, ex.getCode());
    }

    @Test
    void mockPayGuardsAlreadyPaidCrossUserAndUnsupportedChannel() {
        MockPayDTO dto = new MockPayDTO();
        dto.setOrderNo("P1");
        dto.setChannel(2);
        assertEquals(1501, assertThrows(BusinessException.class, () -> service.mockPay(dto)).getCode());

        dto.setChannel(1);
        dto.setMockResult("fail");
        assertEquals(1404, assertThrows(BusinessException.class, () -> service.mockPay(dto)).getCode());

        dto.setMockResult(null);
        PaymentOrder paid = pendingBookingOrder();
        paid.setStatus(1);
        when(paymentOrderMapper.selectOne(any())).thenReturn(paid);
        assertEquals(1203, assertThrows(BusinessException.class, () -> service.mockPay(dto)).getCode());

        paid.setStatus(0);
        paid.setUserId(9999L);
        assertEquals(1002, assertThrows(BusinessException.class, () -> service.mockPay(dto)).getCode());
    }

    @Test
    void mockPayActivatesMembershipCardAndRejectsExpiredCardPayment() {
        PaymentOrder cardOrder = pendingBookingOrder();
        cardOrder.setBizType(1);
        cardOrder.setBizId(1105L);
        cardOrder.setCreateTime(LocalDateTime.of(2026, 12, 9, 21, 0, 0)); // expires 21:15:00
        MembershipCard card = new MembershipCard();
        card.setId(1105L);
        card.setType(2); // monthly
        card.setTotalCredits(0);

        when(paymentOrderMapper.selectOne(any())).thenReturn(cardOrder, cardOrder);
        when(membershipCardMapper.selectById(1105L)).thenReturn(card);
        when(jdbcTemplate.update(contains("UPDATE membership_card"), any(), any(), eq(1105L), eq(1003L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE payment_order SET status = 1"), anyString(), any(), eq(70001L))).thenReturn(1);

        MockPayDTO dto = new MockPayDTO();
        dto.setOrderNo(cardOrder.getOrderNo());
        dto.setChannel(1);
        MockPayVO vo = service.mockPay(dto);

        assertEquals(1, vo.getCardStatus());
        assertEquals("1105", vo.getCardId());
        verify(deductionRecordMapper).insert(any(DeductionRecord.class));

        // Expired card order (created 20:50 -> expired 21:05 < now 21:10)
        cardOrder.setCreateTime(LocalDateTime.of(2026, 12, 9, 20, 50, 0));
        when(paymentOrderMapper.selectOne(any())).thenReturn(cardOrder, cardOrder);
        assertEquals(1404, assertThrows(BusinessException.class, () -> service.mockPay(dto)).getCode());
    }

    @Test
    void getByOrderNoReturnsExpireTimeOnlyWhenBothOrderAndBookingPending() {
        PaymentOrder order = pendingBookingOrder();
        Booking booking = new Booking();
        booking.setId(90001L);
        booking.setStatus(0);
        LocalDateTime tightened = LocalDateTime.of(2026, 12, 9, 21, 5, 10);
        booking.setPayExpireTime(tightened);

        when(paymentOrderMapper.selectOne(any())).thenReturn(order);
        when(refundRecordMapper.selectList(any())).thenReturn(List.of());
        when(bookingMapper.selectById(90001L)).thenReturn(booking);

        PaymentOrderVO pendingVo = service.getByOrderNo(order.getOrderNo());
        assertEquals(tightened, pendingVo.getExpireTime());
        assertEquals(0, pendingVo.getBookingStatus());

        // Once booking cancelled (status=2), expireTime must be null
        booking.setStatus(2);
        PaymentOrderVO cancelledVo = service.getByOrderNo(order.getOrderNo());
        assertNull(cancelledVo.getExpireTime());
    }
}
