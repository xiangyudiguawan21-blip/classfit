package com.classfit.service.impl;

import com.classfit.context.BaseContext;
import com.classfit.dto.BookingCancelDTO;
import com.classfit.dto.BookingCreateDTO;
import com.classfit.dto.BookingPreviewDTO;
import com.classfit.entity.*;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.*;
import com.classfit.support.*;
import com.classfit.vo.BookingCancelVO;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.BookingPreviewVO;
import com.classfit.vo.BookingQrcodeVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserBookingServiceImplTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 12, 0, 0);

    @Mock private BookingMapper bookingMapper;
    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private CourseMapper courseMapper;
    @Mock private CoachMapper coachMapper;
    @Mock private VenueMapper venueMapper;
    @Mock private PaymentOrderMapper paymentOrderMapper;
    @Mock private MembershipCardMapper membershipCardMapper;
    @Mock private DeductionRecordMapper deductionRecordMapper;
    @Mock private RefundRecordMapper refundRecordMapper;
    @Mock private CancelRuleMapper cancelRuleMapper;
    @Mock private CouponMapper couponMapper;
    @Mock private UserCouponMapper userCouponMapper;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private StringRedisTemplate stringRedisTemplate;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private ScheduleStockService scheduleStockService;
    @Mock private BookingOrderPlacer bookingOrderPlacer;
    @Mock private WaitlistPromotionService waitlistPromotionService;
    @Mock private MemberFreezePolicy freezePolicy;
    @Mock private NotificationOutbox notificationEvents;
    @Mock private PlatformTransactionManager transactionManager;
    private final AtomicReference<Instant> testTime = new AtomicReference<>();

    private UserBookingServiceImpl service;

    @BeforeEach
    void setUp() {
        testTime.set(NOW.atZone(SHANGHAI).toInstant());
        Clock clock = new Clock() {
            @Override public ZoneId getZone() { return SHANGHAI; }
            @Override public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
            @Override public Instant instant() { return testTime.get(); }
        };
        service = new UserBookingServiceImpl(
                bookingMapper, scheduleMapper, courseMapper, coachMapper, venueMapper,
                paymentOrderMapper, membershipCardMapper, deductionRecordMapper,
                refundRecordMapper, cancelRuleMapper, couponMapper, userCouponMapper,
                jdbcTemplate, stringRedisTemplate, scheduleStockService, bookingOrderPlacer,
                waitlistPromotionService, new ObjectMapper(), clock, freezePolicy, notificationEvents, transactionManager
        );
        lenient().when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        BaseContext.setUserId(1003L);
    }

    @AfterEach
    void tearDown() {
        BaseContext.clear();
    }

    private CourseSchedule futureSchedule(int hoursAhead) {
        CourseSchedule s = new CourseSchedule();
        s.setId(5001L);
        s.setCourseId(3001L);
        s.setStatus(1);
        s.setCapacity(20);
        s.setBookedCount(5);
        s.setPrice(new BigDecimal("40.00"));
        s.setSaleTime(NOW.minusHours(2));
        s.setStartTime(NOW.plusHours(hoursAhead));
        s.setEndTime(NOW.plusHours(hoursAhead + 1));
        return s;
    }

    @Test
    void previewEvaluatesEligibilityAndCreateDelegatesToOrderPlacer() {
        CourseSchedule schedule = futureSchedule(30);
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(false);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(scheduleStockService.read(5001L)).thenReturn(15);

        BookingPreviewDTO previewDto = new BookingPreviewDTO();
        previewDto.setScheduleId(5001L);
        BookingPreviewVO preview = service.preview(previewDto);
        assertTrue(preview.getCanBook());
        assertEquals(new BigDecimal("40.00"), preview.getPayAmount());
        assertEquals(15, preview.getRemain());

        // Create: rate limit ok, lock acquired, delegates to BookingOrderPlacer
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), anyString(), anyString())).thenReturn(1L);
        when(valueOps.setIfAbsent(contains("booking:lock:"), eq("1"), any())).thenReturn(true);
        BookingCreateVO expected = new BookingCreateVO();
        expected.setBookingId("90001");
        expected.setStatus(0);
        when(bookingOrderPlacer.place(1003L, 5001L, null, null, null, 1, null, true, null)).thenReturn(expected);

        BookingCreateDTO createDto = new BookingCreateDTO();
        createDto.setScheduleId(5001L);
        createDto.setSource("miniapp");
        assertEquals("90001", service.create(createDto).getBookingId());
        verify(stringRedisTemplate).delete("booking:lock:1003:5001");

        // source=agent without agentSessionId -> 1003
        createDto.setSource("agent");
        createDto.setAgentSessionId(" ");
        assertEquals(1003, assertThrows(BusinessException.class, () -> service.create(createDto)).getCode());

        // Frozen user -> 1205
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(true);
        createDto.setSource("miniapp");
        assertEquals(1205, assertThrows(BusinessException.class, () -> service.create(createDto)).getCode());
    }

    @Test
    void rateLimitSpansMinuteBoundaryAndRecoversWithoutExtendingOnRejection() {
        testTime.set(NOW.plusSeconds(50).atZone(SHANGHAI).toInstant());
        when(scheduleMapper.selectById(5001L)).thenReturn(futureSchedule(30));
        when(valueOps.setIfAbsent(anyString(), eq("1"), any())).thenReturn(true);
        when(bookingOrderPlacer.place(1003L, 5001L, null, null, null, 1, null, true, null))
                .thenReturn(new BookingCreateVO());
        List<Long> accepted = new ArrayList<>();
        List<String> members = new ArrayList<>();
        when(stringRedisTemplate.execute(any(RedisScript.class), eq(List.of("risk:booking:sw:1003")),
                anyString(), anyString())).thenAnswer(invocation -> {
            RedisScript<?> script = invocation.getArgument(0);
            assertTrue(script.getScriptAsString().contains("ZREMRANGEBYSCORE"));
            assertTrue(script.getScriptAsString().contains("PEXPIRE"));
            long now = Long.parseLong(invocation.getArgument(2));
            assertEquals(testTime.get().toEpochMilli(), now);
            accepted.removeIf(timestamp -> timestamp <= now - 60000);
            if (accepted.size() >= 10) return 0L;
            String member = invocation.getArgument(3);
            assertFalse(members.contains(member));
            members.add(member);
            accepted.add(now);
            return 1L;
        });
        SimpleTransactionStatus auditStatus = new SimpleTransactionStatus();
        when(transactionManager.getTransaction(any(TransactionDefinition.class))).thenAnswer(invocation -> {
            TransactionDefinition definition = invocation.getArgument(0);
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, definition.getPropagationBehavior());
            return auditStatus;
        });
        BookingCreateDTO dto = new BookingCreateDTO();
        dto.setScheduleId(5001L);
        dto.setSource("miniapp");
        for (int i = 0; i < 10; i++) assertNotNull(service.create(dto));
        testTime.updateAndGet(time -> time.plusSeconds(15));
        assertEquals(1202, assertThrows(BusinessException.class, () -> service.create(dto)).getCode());
        assertEquals(10, accepted.size());
        verify(jdbcTemplate).update(contains("INSERT INTO risk_log"), anyLong(), eq(1003L),
                eq(""), eq(""), eq("同用户 60 秒内约课超过 10 次"));
        verify(transactionManager).commit(auditStatus);
        testTime.updateAndGet(time -> time.plusSeconds(61));
        assertNotNull(service.create(dto));
        assertEquals(1, accepted.size());
        verify(bookingOrderPlacer, times(11)).place(1003L, 5001L, null, null, null, 1, null, true, null);
    }

    @Test
    void cancelPaidBookingUsesSnapshotRuleCreatesRefundAndPromotesWaitlist() {
        // 6 hours before start -> matches 0h tier (50% penalty = 20.00, refund = 20.00) from booking snapshot
        CourseSchedule schedule = futureSchedule(6);
        Booking b = new Booking();
        b.setId(90001L);
        b.setUserId(1003L);
        b.setScheduleId(5001L);
        b.setStatus(1);
        b.setTotalAmount(new BigDecimal("40.00"));
        b.setPayAmount(new BigDecimal("40.00"));
        b.setCancelRuleSnapshot("[{\"hoursBefore\":24,\"feeRatio\":0,\"deductCredits\":0},"
                + "{\"hoursBefore\":0,\"feeRatio\":0.5,\"deductCredits\":0}]");

        PaymentOrder pay = new PaymentOrder();
        pay.setId(70001L);
        pay.setUserId(1003L);
        pay.setAmount(new BigDecimal("40.00"));
        pay.setRefundAmount(BigDecimal.ZERO);
        pay.setStatus(1);
        pay.setChannel(1);

        when(bookingMapper.selectById(90001L)).thenReturn(b);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(bookingMapper.selectOne(any())).thenReturn(b);
        when(paymentOrderMapper.findForBooking(90001L, true)).thenReturn(pay);

        // Without confirmPenalty=true -> 1003 prompt
        BookingCancelDTO noConfirm = new BookingCancelDTO();
        noConfirm.setConfirmPenalty(false);
        assertEquals(1003, assertThrows(BusinessException.class, () -> service.cancel(90001L, noConfirm)).getCode());

        // With confirmPenalty=true -> status=5 refunding, penalty=20, refund=20, waitlist promoted
        BookingCancelDTO confirmed = new BookingCancelDTO();
        confirmed.setConfirmPenalty(true);
        confirmed.setReason("临时加班");
        when(jdbcTemplate.update(contains("UPDATE booking SET status = ?"), eq(5), eq(NOW),
                eq(new BigDecimal("20.00")), eq("临时加班"), eq(90001L), eq(1))).thenReturn(1);
        when(waitlistPromotionService.tryPromote(5001L)).thenReturn(true);

        BookingCancelVO vo = service.cancel(90001L, confirmed);

        assertEquals(5, vo.getStatus());
        assertEquals(new BigDecimal("20.00"), vo.getCancelPenalty());
        assertEquals(new BigDecimal("20.00"), vo.getRefundAmount());
        assertTrue(vo.getWaitlistNotified());
        verify(refundRecordMapper).insert(any(RefundRecord.class));
        verify(notificationEvents).bookingCancelled(eq(1003L), eq(90001L), contains("退款正在处理"));
    }

    @Test
    void cancelUnpaidBookingClosesPaymentAndQrcodeValidatesConfirmedStatus() {
        CourseSchedule schedule = futureSchedule(30);
        Booking unpaid = new Booking();
        unpaid.setId(90002L);
        unpaid.setUserId(1003L);
        unpaid.setScheduleId(5001L);
        unpaid.setCourseId(3001L);
        unpaid.setStatus(0);
        unpaid.setCheckinCode("CHK88888");

        when(bookingMapper.selectById(90002L)).thenReturn(unpaid);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(bookingMapper.selectOne(any())).thenReturn(unpaid);
        when(jdbcTemplate.update(contains("UPDATE payment_order SET status = 2"), eq(NOW), eq(90002L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE booking SET status = ?"), eq(2), eq(NOW),
                eq(BigDecimal.ZERO), eq(""), eq(90002L), eq(0))).thenReturn(1);
        when(waitlistPromotionService.tryPromote(5001L)).thenReturn(false);
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);
        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5001L))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("FROM group_buy_member"), eq(Integer.class), eq(5001L))).thenReturn(0);

        BookingCancelVO vo = service.cancel(90002L, new BookingCancelDTO());
        assertEquals(2, vo.getStatus());
        assertFalse(vo.getWaitlistNotified());
        verify(jdbcTemplate).update(contains("UPDATE payment_order SET status = 2"), eq(NOW), eq(90002L));

        // QR code requires confirmed (status=1)
        assertEquals(1405, assertThrows(BusinessException.class, () -> service.qrcode(90002L)).getCode());
        unpaid.setStatus(1);
        Course c = new Course();
        c.setName("燃脂搏击");
        when(courseMapper.selectById(3001L)).thenReturn(c);
        BookingQrcodeVO qr = service.qrcode(90002L);
        assertEquals("classfit://checkin?code=CHK88888&bookingId=90002", qr.getQrContent());
        assertEquals(schedule.getStartTime().plusMinutes(30), qr.getExpireTime());
    }

    @Test
    void previewCreateMyDetailAndFreeCancelReturnCardAndCoupon() {
        CourseSchedule schedule = futureSchedule(30);
        schedule.setPrice(new BigDecimal("49.00"));
        when(scheduleMapper.selectById(5001L)).thenReturn(schedule);

        // Preview with card (0 pay) and coupon mutual checks + frozen check
        MembershipCard card = new MembershipCard();
        card.setId(1101L);
        card.setUserId(1003L);
        card.setName("10次燃脂卡");
        card.setType(1);
        card.setStatus(1);
        card.setTotalCredits(10);
        card.setUsedCredits(2);
        card.setValidUntil(NOW.plusDays(60));
        when(membershipCardMapper.selectById(1101L)).thenReturn(card);
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(false);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5001L))).thenReturn(0L);
        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5001L))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("FROM group_buy_member"), eq(Integer.class), eq(5001L))).thenReturn(0);
        when(scheduleStockService.read(5001L)).thenReturn(16);

        BookingPreviewDTO cardPrev = new BookingPreviewDTO();
        cardPrev.setScheduleId(5001L);
        cardPrev.setCardId(1101L);
        BookingPreviewVO voCard = service.preview(cardPrev);
        assertTrue(voCard.getCanBook());
        assertEquals(BigDecimal.ZERO, voCard.getPayAmount());
        assertEquals("1101", voCard.getCardId());

        // Preview when frozen -> throws 1004
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(true);
        BookingPreviewDTO cashPrev = new BookingPreviewDTO();
        cashPrev.setScheduleId(5001L);
        assertEquals(1004, assertThrows(BusinessException.class, () -> service.preview(cashPrev)).getCode());

        // Create guards: frozen -> 1205; source=agent missing session -> 1003; lock busy -> 1203
        BookingCreateDTO createDto = new BookingCreateDTO();
        createDto.setScheduleId(5001L);
        assertEquals(1205, assertThrows(BusinessException.class, () -> service.create(createDto)).getCode());

        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(false);
        when(stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(), anyString(), anyString())).thenReturn(1L);
        createDto.setSource("agent");
        assertEquals(1003, assertThrows(BusinessException.class, () -> service.create(createDto)).getCode());

        createDto.setSource("miniapp");
        when(valueOps.setIfAbsent(contains("booking:lock:1003:5001"), eq("1"), any())).thenReturn(false);
        assertEquals(1203, assertThrows(BusinessException.class, () -> service.create(createDto)).getCode());

        // my() with status filter + invalid status
        com.classfit.dto.BookingListQueryDTO listQuery = new com.classfit.dto.BookingListQueryDTO();
        listQuery.setPage(1);
        listQuery.setPageSize(10);
        listQuery.setStatus("0,1");
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<com.classfit.vo.BookingListVO> mpPage =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10);
        mpPage.setRecords(List.of());
        mpPage.setTotal(0);
        when(bookingMapper.selectMyPage(any(), eq(1003L), eq(listQuery), eq(List.of(0, 1)))).thenReturn(mpPage);
        assertEquals(0, service.my(listQuery).getTotal());

        listQuery.setStatus("99");
        assertEquals(1003, assertThrows(BusinessException.class, () -> service.my(listQuery)).getCode());

        // Free-tier cancel (>24h) returns card credit and unused coupon
        Booking freeBooking = new Booking();
        freeBooking.setId(90009L);
        freeBooking.setUserId(1003L);
        freeBooking.setScheduleId(5001L);
        freeBooking.setStatus(1);
        freeBooking.setTotalAmount(new BigDecimal("49.00"));
        freeBooking.setPayAmount(BigDecimal.ZERO);
        freeBooking.setCardId(1101L);
        freeBooking.setUserCouponId(8001L);
        freeBooking.setCancelRuleSnapshot("[{\"hoursBefore\":24,\"feeRatio\":0,\"deductCredits\":0}]");

        UserCoupon usedCoupon = new UserCoupon();
        usedCoupon.setId(8001L);
        usedCoupon.setUserId(1003L);
        usedCoupon.setCouponId(7001L);
        usedCoupon.setStatus(1);
        usedCoupon.setExpiredAt(NOW.plusDays(10));

        when(bookingMapper.selectById(90009L)).thenReturn(freeBooking);
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(schedule);
        when(bookingMapper.selectOne(any())).thenReturn(freeBooking);
        when(userCouponMapper.selectById(8001L)).thenReturn(usedCoupon);
        when(jdbcTemplate.update(contains("UPDATE membership_card SET used_credits = used_credits - 1"), eq(1101L), eq(1003L))).thenReturn(1);
        when(jdbcTemplate.queryForObject(contains("SELECT used_credits"), eq(Integer.class), eq(1101L))).thenReturn(1);
        when(jdbcTemplate.queryForObject(contains("SELECT total_credits"), eq(Integer.class), eq(1101L))).thenReturn(10);
        when(jdbcTemplate.update(contains("UPDATE user_coupon SET status = 0"), eq(8001L), eq(1003L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE coupon SET used_num"), eq(7001L))).thenReturn(1);
        when(jdbcTemplate.update(contains("UPDATE booking SET status = ?"), eq(2), eq(NOW),
                eq(new BigDecimal("0.00")), eq("计划有变"), eq(90009L), eq(1))).thenReturn(1);
        when(waitlistPromotionService.tryPromote(5001L)).thenReturn(false);

        BookingCancelDTO freeCancelDto = new BookingCancelDTO();
        freeCancelDto.setReason("计划有变");
        BookingCancelVO freeVo = service.cancel(90009L, freeCancelDto);
        assertEquals(2, freeVo.getStatus());
        assertEquals(1, freeVo.getRefundCredits());
        assertTrue(freeVo.getCouponReturned());
        verify(deductionRecordMapper).insert(any(DeductionRecord.class));
    }
}
