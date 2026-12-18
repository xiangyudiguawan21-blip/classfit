package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.dto.WaitlistConfirmDTO;
import com.classfit.dto.WaitlistJoinDTO;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.Waitlist;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.WaitlistMapper;
import com.classfit.service.impl.UserWaitlistServiceImpl;
import com.classfit.support.*;
import com.classfit.vo.BookingCreateVO;
import com.classfit.vo.WaitlistCancelVO;
import com.classfit.vo.WaitlistConfirmVO;
import com.classfit.vo.WaitlistJoinVO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WaitlistAndPolicyTest {

    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 10, 18, 50, 0);

    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private WaitlistMapper waitlistMapper;
    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ZSetOperations<String, String> zSetOps;
    @Mock private NotificationOutbox notificationOutbox;
    @Mock private ScheduleStockService stockService;
    @Mock private WaitlistPromotionService promotionMock;
    @Mock private BookingOrderPlacer orderPlacer;
    @Mock private MemberFreezePolicy freezePolicy;

    private Clock clock;

    @BeforeEach
    void setUp() {
        clock = Clock.fixed(NOW.atZone(SHANGHAI).toInstant(), SHANGHAI);
        lenient().when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        BaseContext.setUserId(1003L);
    }

    @AfterEach
    void tearDown() {
        BaseContext.clear();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void waitlistPromotionClampsExpireAtToStartTimeAndStopsAfterStart() {
        WaitlistPromotionService svc = new WaitlistPromotionService(
                scheduleMapper, waitlistMapper, jdbcTemplate, redisTemplate, clock, notificationOutbox
        );
        // Start time in 6 minutes (18:56) -> expireAt clamped from 19:00 to 18:56
        CourseSchedule near = new CourseSchedule();
        near.setId(5002L);
        near.setStartTime(LocalDateTime.of(2026, 12, 10, 18, 56, 0));
        Waitlist head = new Waitlist();
        head.setId(6001L);
        head.setUserId(1003L);
        head.setScheduleId(5002L);
        head.setStatus(0);

        when(scheduleMapper.selectByIdForUpdate(5002L)).thenReturn(near);
        when(zSetOps.range("waitlist:queue:5002", 0, 0)).thenReturn(Set.of("6001"));
        when(waitlistMapper.selectById(6001L)).thenReturn(head);
        when(jdbcTemplate.update(contains("UPDATE waitlist SET status = 1"), eq(NOW), eq(near.getStartTime()), eq(6001L)))
                .thenReturn(1);

        TransactionSynchronizationManager.initSynchronization();
        assertTrue(svc.tryPromote(5002L));
        verify(notificationOutbox).waitlistPromoted(1003L, 6001L, near.getStartTime());
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCommit());
        verify(zSetOps).remove("waitlist:queue:5002", "6001");

        // Already started -> refuses promotion
        near.setStartTime(NOW);
        assertFalse(svc.tryPromote(5002L));
    }

    @Test
    void waitlistJoinConfirmAndCancelCoverFullLifecycle() {
        UserWaitlistServiceImpl svc = new UserWaitlistServiceImpl(
                waitlistMapper, scheduleMapper, jdbcTemplate, redisTemplate,
                stockService, promotionMock, orderPlacer, clock, freezePolicy
        );
        CourseSchedule full = new CourseSchedule();
        full.setId(5002L);
        full.setStatus(2);
        full.setCapacity(20);
        full.setBookedCount(20);
        full.setStartTime(LocalDateTime.of(2026, 12, 10, 20, 0, 0));
        full.setEndTime(LocalDateTime.of(2026, 12, 10, 21, 0, 0));

        when(scheduleMapper.selectByIdForUpdate(5002L)).thenReturn(full);
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(false);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5002L))).thenReturn(0L);
        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5002L))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("FROM group_buy_member"), eq(Integer.class), eq(5002L))).thenReturn(0);
        doAnswer(inv -> {
            ((Waitlist) inv.getArgument(0)).setId(6001L);
            return 1;
        }).when(waitlistMapper).insert(any(Waitlist.class));
        when(zSetOps.rank("waitlist:queue:5002", "6001")).thenReturn(0L);

        WaitlistJoinDTO joinDto = new WaitlistJoinDTO();
        joinDto.setScheduleId(5002L);
        WaitlistJoinVO joined = svc.join(joinDto);
        assertEquals("6001", joined.getWaitlistId());
        assertEquals(1, joined.getPosition());

        // Duplicate waitlist -> 1301
        doThrow(new DuplicateKeyException("uk")).when(waitlistMapper).insert(any(Waitlist.class));
        assertEquals(1301, assertThrows(BusinessException.class, () -> svc.join(joinDto)).getCode());

        // Confirm within hold window
        Waitlist holding = new Waitlist();
        holding.setId(6001L);
        holding.setUserId(1003L);
        holding.setScheduleId(5002L);
        holding.setStatus(1);
        holding.setExpireAt(NOW.plusMinutes(5));
        when(waitlistMapper.selectById(6001L)).thenReturn(holding);

        BookingCreateVO created = new BookingCreateVO();
        created.setBookingId("90055");
        created.setOrderNo("B202612100001");
        created.setStatus(1);
        created.setPayAmount(BigDecimal.ZERO);
        created.setNeedPay(false);
        created.setRemain(0);
        when(orderPlacer.place(1003L, 5002L, 1101L, null, "", 1, null, false, 6001L)).thenReturn(created);

        WaitlistConfirmDTO confirmDto = new WaitlistConfirmDTO();
        confirmDto.setCardId(1101L);
        WaitlistConfirmVO confirmed = svc.confirm(6001L, confirmDto);
        assertEquals("90055", confirmed.getBookingId());

        // Expired confirm -> 1303
        holding.setExpireAt(NOW);
        assertEquals(1303, assertThrows(BusinessException.class, () -> svc.confirm(6001L, confirmDto)).getCode());

        // Active quit while holding promotes next member
        holding.setExpireAt(NOW.plusMinutes(5));
        when(jdbcTemplate.update(contains("UPDATE waitlist SET status = 2"), eq(NOW), eq(6001L))).thenReturn(1);
        when(promotionMock.tryPromote(5002L)).thenReturn(true);
        WaitlistCancelVO cancelled = svc.cancel(6001L);
        assertTrue(cancelled.getNextWaitlistNotified());
    }

    @Test
    void waitlistMyPositionAndGuardBranchesCoverRemainingPaths() {
        UserWaitlistServiceImpl svc = new UserWaitlistServiceImpl(
                waitlistMapper, scheduleMapper, jdbcTemplate, redisTemplate,
                stockService, promotionMock, orderPlacer, clock, freezePolicy
        );

        WaitlistJoinDTO joinDto = new WaitlistJoinDTO();
        joinDto.setScheduleId(5099L);
        when(scheduleMapper.selectByIdForUpdate(5099L)).thenReturn(null);
        assertEquals(1209, assertThrows(BusinessException.class, () -> svc.join(joinDto)).getCode());

        CourseSchedule open = new CourseSchedule();
        open.setId(5099L);
        open.setStatus(1);
        open.setCapacity(20);
        open.setBookedCount(10);
        open.setStartTime(NOW.plusHours(5));
        open.setEndTime(NOW.plusHours(6));
        when(scheduleMapper.selectByIdForUpdate(5099L)).thenReturn(open);
        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(true);
        assertEquals(1205, assertThrows(BusinessException.class, () -> svc.join(joinDto)).getCode());

        when(freezePolicy.isFrozen(1003L, NOW)).thenReturn(false);
        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5099L))).thenReturn(1L);
        assertEquals(1203, assertThrows(BusinessException.class, () -> svc.join(joinDto)).getCode());

        when(jdbcTemplate.queryForObject(contains("FROM booking"), eq(Long.class), eq(1003L), eq(5099L))).thenReturn(0L);
        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5099L))).thenReturn(0);
        when(jdbcTemplate.queryForObject(contains("FROM group_buy_member"), eq(Integer.class), eq(5099L))).thenReturn(0);
        assertEquals(1207, assertThrows(BusinessException.class, () -> svc.join(joinDto)).getCode());

        Waitlist w = new Waitlist();
        w.setId(6010L);
        w.setUserId(1003L);
        w.setScheduleId(5099L);
        w.setStatus(0);
        w.setCreateTime(NOW.minusMinutes(10));
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Waitlist> page =
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(1, 10);
        page.setRecords(java.util.List.of(w));
        page.setTotal(1);
        when(waitlistMapper.selectPage(any(), any())).thenReturn(page);
        when(scheduleMapper.selectById(5099L)).thenReturn(open);
        when(redisTemplate.opsForZSet()).thenReturn(zSetOps);
        when(zSetOps.rank("waitlist:queue:5099", "6010")).thenReturn(1L);
        when(zSetOps.size("waitlist:queue:5099")).thenReturn(3L);
        when(stockService.read(5099L)).thenReturn(0);

        com.classfit.dto.WaitlistListQueryDTO q = new com.classfit.dto.WaitlistListQueryDTO();
        q.setPage(1);
        q.setPageSize(10);
        q.setStatus("0,1");
        var pageRes = svc.my(q);
        assertEquals(1, pageRes.getTotal());
        assertEquals(2, pageRes.getRecords().get(0).getPosition());

        when(waitlistMapper.selectOne(any())).thenReturn(w);
        var pos = svc.position(5099L);
        assertEquals("6010", pos.getWaitlistId());
        assertEquals(2, pos.getPosition());
        assertEquals(3, pos.getWaitlistCount());

        Waitlist other = new Waitlist();
        other.setId(6011L);
        other.setUserId(9999L);
        when(waitlistMapper.selectById(6011L)).thenReturn(other);
        assertEquals(1002, assertThrows(BusinessException.class, () -> svc.confirm(6011L, new WaitlistConfirmDTO())).getCode());

        Waitlist expired = new Waitlist();
        expired.setId(6012L);
        expired.setUserId(1003L);
        expired.setStatus(1);
        expired.setExpireAt(NOW.minusSeconds(1));
        when(waitlistMapper.selectById(6012L)).thenReturn(expired);
        assertEquals(1303, assertThrows(BusinessException.class, () -> svc.confirm(6012L, new WaitlistConfirmDTO())).getCode());

        Waitlist converted = new Waitlist();
        converted.setId(6013L);
        converted.setUserId(1003L);
        converted.setStatus(1);
        converted.setConvertedBookingId(99999L);
        when(waitlistMapper.selectById(6013L)).thenReturn(converted);
        assertEquals(1203, assertThrows(BusinessException.class, () -> svc.confirm(6013L, new WaitlistConfirmDTO())).getCode());
        assertEquals(1405, assertThrows(BusinessException.class, () -> svc.cancel(6013L)).getCode());
    }

    @Test
    void couponPricingAndMemberFreezePolicyEnforceAllBoundaries() {
        // Fixed coupon
        assertEquals(new BigDecimal("10.00"),
                CouponPricing.bookingDiscount(1, new BigDecimal("40.00"), new BigDecimal("10.00"), null, new BigDecimal("49.00")));
        // Below threshold -> 1401
        assertEquals(1401, assertThrows(BusinessException.class, () ->
                CouponPricing.bookingDiscount(1, new BigDecimal("40.00"), new BigDecimal("10.00"), null, new BigDecimal("39.99"))).getCode());
        // Discount ratio (0.85 -> 15% off of 49.00 = 7.35)
        assertEquals(new BigDecimal("7.35"),
                CouponPricing.bookingDiscount(2, BigDecimal.ZERO, null, new BigDecimal("0.85"), new BigDecimal("49.00")));
        // Card-only coupon (type=3) rejected for booking -> 1401
        assertEquals(1401, assertThrows(BusinessException.class, () ->
                CouponPricing.bookingDiscount(3, BigDecimal.ZERO, new BigDecimal("20.00"), null, new BigDecimal("49.00"))).getCode());

        // MemberFreezePolicy
        MemberFreezePolicy policy = new MemberFreezePolicy(jdbcTemplate);
        when(jdbcTemplate.query(contains("SELECT freeze_until"), any(ResultSetExtractor.class), eq(1003L)))
                .thenReturn(NOW.plusDays(3))
                .thenReturn(NOW)
                .thenReturn(null);
        assertTrue(policy.isFrozen(1003L, NOW));
        assertFalse(policy.isFrozen(1003L, NOW));
        assertFalse(policy.isFrozen(1003L, NOW));
    }
}
