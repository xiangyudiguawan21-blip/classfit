package com.classfit.support;

import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.vo.BookingCreateVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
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
class BookingOrderPlacerTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    @Mock private BookingMapper bookingMapper;
    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private PaymentOrderMapper paymentOrderMapper;
    @Mock private MembershipCardMapper membershipCardMapper;
    @Mock private DeductionRecordMapper deductionRecordMapper;
    @Mock private CancelRuleMapper cancelRuleMapper;
    @Mock private CouponMapper couponMapper;
    @Mock private UserCouponMapper userCouponMapper;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private StringRedisTemplate stringRedisTemplate;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private ScheduleStockService scheduleStockService;
    @Mock private ScheduleCapacity capacity;
    @Mock private NotificationOutbox notificationEvents;

    private BookingOrderPlacer placer;

    private BookingOrderPlacer buildPlacer(String isoInstant) {
        Clock fixed = Clock.fixed(Instant.parse(isoInstant), SHANGHAI);
        return new BookingOrderPlacer(
                bookingMapper, scheduleMapper, paymentOrderMapper, membershipCardMapper,
                deductionRecordMapper, cancelRuleMapper, couponMapper, userCouponMapper,
                jdbcTemplate, stringRedisTemplate, scheduleStockService, capacity,
                new ObjectMapper(), fixed, notificationEvents
        );
    }

    @BeforeEach
    void setUp() {
        // 2026-12-09 20:57:29.734+08:00 (UT-BE-001 / 3ac52b4 秒精度边界用例)
        placer = buildPlacer("2026-12-09T12:57:29.734Z");
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(cancelRuleMapper.selectList(any())).thenReturn(List.of());
    }

    private CourseSchedule openSchedule(LocalDateTime startTime) {
        CourseSchedule s = new CourseSchedule();
        s.setId(5001L);
        s.setVenueId(2001L);
        s.setCourseId(3001L);
        s.setCoachId(4001L);
        s.setStatus(1);
        s.setCapacity(20);
        s.setBookedCount(4);
        s.setPrice(new BigDecimal("49.00"));
        s.setSaleTime(LocalDateTime.of(2026, 12, 9, 18, 0, 0));
        s.setStartTime(startTime);
        s.setEndTime(startTime.plusHours(1));
        return s;
    }

    @Test
    void cashBookingTruncatesMillisecondsForPayExpireTime() {
        CourseSchedule schedule = openSchedule(LocalDateTime.of(2026, 12, 10, 19, 0, 0));
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(capacity.available(eq(schedule), any(), isNull())).thenReturn(16);
        when(capacity.hasGroupHold(eq(5001L), eq(1003L), any())).thenReturn(false);
        when(scheduleStockService.tryDeduct(5001L, 16)).thenReturn(true);
        when(scheduleStockService.read(5001L)).thenReturn(15);
        doAnswer(inv -> {
            Booking b = inv.getArgument(0);
            b.setId(90001L);
            return 1;
        }).when(bookingMapper).insert(any(Booking.class));
        when(jdbcTemplate.update(contains("UPDATE course_schedule"), eq(5001L))).thenReturn(1);

        BookingCreateVO vo = placer.place(1003L, 5001L, null, null, "测试", 1, null, true, null);

        LocalDateTime expectedCreated = LocalDateTime.of(2026, 12, 9, 20, 57, 29);
        LocalDateTime expectedExpire = LocalDateTime.of(2026, 12, 9, 21, 12, 29);
        assertEquals(0, vo.getStatus());
        assertTrue(vo.getNeedPay());
        assertEquals(new BigDecimal("49.00"), vo.getPayAmount());
        assertEquals(expectedExpire, vo.getExpireTime());
        assertNotNull(vo.getPaymentOrderNo());
        assertEquals(15, vo.getRemain());

        ArgumentCaptor<Booking> bookingCap = ArgumentCaptor.forClass(Booking.class);
        verify(bookingMapper).insert(bookingCap.capture());
        assertEquals(expectedCreated, bookingCap.getValue().getCreateTime());
        assertEquals(expectedExpire, bookingCap.getValue().getPayExpireTime());

        ArgumentCaptor<PaymentOrder> payCap = ArgumentCaptor.forClass(PaymentOrder.class);
        verify(paymentOrderMapper).insert(payCap.capture());
        assertEquals(expectedCreated, payCap.getValue().getCreateTime());
        assertEquals(new BigDecimal("49.00"), payCap.getValue().getAmount());
        verify(notificationEvents, never()).bookingConfirmed(any(), any(), any());
    }

    @Test
    void cashBookingWithin15MinutesTightensDeadlineToStartTime() {
        LocalDateTime nearStart = LocalDateTime.of(2026, 12, 9, 21, 5, 0);
        CourseSchedule schedule = openSchedule(nearStart);
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(capacity.available(eq(schedule), any(), isNull())).thenReturn(16);
        when(capacity.hasGroupHold(eq(5001L), eq(1003L), any())).thenReturn(false);
        when(scheduleStockService.tryDeduct(5001L, 16)).thenReturn(true);
        doAnswer(inv -> {
            ((Booking) inv.getArgument(0)).setId(90002L);
            return 1;
        }).when(bookingMapper).insert(any(Booking.class));
        when(jdbcTemplate.update(contains("UPDATE course_schedule"), eq(5001L))).thenReturn(1);

        BookingCreateVO vo = placer.place(1003L, 5001L, null, null, null, 1, null, true, null);

        assertEquals(nearStart, vo.getExpireTime());
    }

    @Test
    void cardBookingSkipsPaymentAndConfirmsImmediately() {
        CourseSchedule schedule = openSchedule(LocalDateTime.of(2026, 12, 10, 19, 0, 0));
        MembershipCard card = new MembershipCard();
        card.setId(1101L);
        card.setUserId(1003L);
        card.setType(1);
        card.setStatus(1);
        card.setTotalCredits(10);
        card.setUsedCredits(2);
        card.setValidUntil(LocalDateTime.of(2027, 1, 1, 0, 0, 0));

        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(membershipCardMapper.selectById(1101L)).thenReturn(card);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(capacity.available(eq(schedule), any(), isNull())).thenReturn(16);
        when(capacity.hasGroupHold(eq(5001L), eq(1003L), any())).thenReturn(false);
        when(scheduleStockService.tryDeduct(5001L, 16)).thenReturn(true);
        doAnswer(inv -> {
            ((Booking) inv.getArgument(0)).setId(90003L);
            return 1;
        }).when(bookingMapper).insert(any(Booking.class));
        when(jdbcTemplate.queryForObject(contains("FROM booking WHERE checkin_code"), eq(Long.class), anyString())).thenReturn(0L);
        when(jdbcTemplate.update(contains("UPDATE membership_card"), eq(1101L), eq(1003L))).thenReturn(1);
        when(jdbcTemplate.queryForObject(contains("SELECT used_credits"), eq(Integer.class), eq(1101L))).thenReturn(3);
        when(jdbcTemplate.queryForObject(contains("SELECT total_credits"), eq(Integer.class), eq(1101L))).thenReturn(10);
        when(jdbcTemplate.update(contains("UPDATE course_schedule"), eq(5001L))).thenReturn(1);

        BookingCreateVO vo = placer.place(1003L, 5001L, 1101L, null, "", 1, null, true, null);

        assertEquals(1, vo.getStatus());
        assertFalse(vo.getNeedPay());
        assertEquals(BigDecimal.ZERO, vo.getPayAmount());
        assertNull(vo.getPaymentOrderNo());
        assertNull(vo.getExpireTime());
        assertEquals(1, vo.getDeductCredits());
        verify(paymentOrderMapper, never()).insert(any());
        verify(deductionRecordMapper).insert(any(DeductionRecord.class));
        verify(notificationEvents).bookingConfirmed(eq(1003L), eq(90003L), eq(schedule.getStartTime()));
    }

    @Test
    void couponBookingAppliesDiscountAndMarksCouponUsed() {
        CourseSchedule schedule = openSchedule(LocalDateTime.of(2026, 12, 10, 19, 0, 0));
        UserCoupon uc = new UserCoupon();
        uc.setId(8001L);
        uc.setUserId(1003L);
        uc.setCouponId(7001L);
        uc.setStatus(0);
        uc.setExpiredAt(LocalDateTime.of(2026, 12, 31, 23, 59, 59));
        Coupon coupon = new Coupon();
        coupon.setId(7001L);
        coupon.setType(1);
        coupon.setThresholdAmount(new BigDecimal("40.00"));
        coupon.setDiscountAmount(new BigDecimal("10.00"));

        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(userCouponMapper.selectById(8001L)).thenReturn(uc);
        when(couponMapper.selectById(7001L)).thenReturn(coupon);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(capacity.available(eq(schedule), any(), isNull())).thenReturn(16);
        when(capacity.hasGroupHold(eq(5001L), eq(1003L), any())).thenReturn(false);
        when(scheduleStockService.tryDeduct(5001L, 16)).thenReturn(true);
        doAnswer(inv -> {
            ((Booking) inv.getArgument(0)).setId(90004L);
            return 1;
        }).when(bookingMapper).insert(any(Booking.class));
        when(jdbcTemplate.update(contains("UPDATE user_coupon"), eq(90004L), any(), eq(8001L), eq(1003L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE coupon"), eq(7001L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE course_schedule"), eq(5001L))).thenReturn(1);

        BookingCreateVO vo = placer.place(1003L, 5001L, null, 8001L, "", 1, null, true, null);

        assertEquals(new BigDecimal("10.00"), vo.getCouponDiscount());
        assertEquals(new BigDecimal("39.00"), vo.getPayAmount());
        assertEquals(0, vo.getStatus());
    }

    @Test
    void rejectsCardAndCouponTogetherAndInvalidStates() {
        CourseSchedule schedule = openSchedule(LocalDateTime.of(2026, 12, 10, 19, 0, 0));
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);

        BusinessException mutualEx = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, 1101L, 8001L, "", 1, null, true, null));
        assertEquals(1401, mutualEx.getCode());

        // Not yet on sale -> 1206
        schedule.setStatus(0);
        BusinessException notSale = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, null, null, "", 1, null, true, null));
        assertEquals(1206, notSale.getCode());

        // Full -> 1201
        schedule.setStatus(2);
        BusinessException full = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, null, null, "", 1, null, true, null));
        assertEquals(1201, full.getCode());

        // Cancelled -> 1207
        schedule.setStatus(4);
        BusinessException cancelled = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, null, null, "", 1, null, true, null));
        assertEquals(1207, cancelled.getCode());

        // Missing -> 1209
        when(scheduleMapper.selectById(9999L)).thenReturn(null);
        BusinessException missing = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 9999L, null, null, "", 1, null, true, null));
        assertEquals(1209, missing.getCode());
    }

    @Test
    void rejectsDuplicateBookingAndRedisDeductExhausted() {
        CourseSchedule schedule = openSchedule(LocalDateTime.of(2026, 12, 10, 19, 0, 0));
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(1L);

        BusinessException dup = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, null, null, "", 1, null, true, null));
        assertEquals(1203, dup.getCode());

        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(capacity.available(eq(schedule), any(), isNull())).thenReturn(0);
        when(scheduleStockService.tryDeduct(5001L, 0)).thenReturn(false);

        BusinessException noStock = assertThrows(BusinessException.class,
                () -> placer.place(1003L, 5001L, null, null, "", 1, null, true, null));
        assertEquals(1201, noStock.getCode());
    }
}
