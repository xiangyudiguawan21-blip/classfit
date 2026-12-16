package com.classfit.support;

import com.classfit.entity.CourseSchedule;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ScheduleCapacityAndStockTest {

    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;

    @AfterEach
    void clearTxSync() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void scheduleCapacityComputesCrossChannelAvailabilityAndFloorsAtZero() {
        ScheduleCapacity capacity = new ScheduleCapacity(jdbcTemplate);
        CourseSchedule s = new CourseSchedule();
        s.setId(5001L);
        s.setCapacity(20);
        s.setBookedCount(15);
        LocalDateTime now = LocalDateTime.of(2026, 12, 9, 20, 0, 0);

        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5001L), eq(now), isNull(), isNull()))
                .thenReturn(2);
        when(jdbcTemplate.queryForObject(contains("FROM group_buy_member"), eq(Integer.class), eq(5001L), eq(now)))
                .thenReturn(2);
        assertEquals(1, capacity.available(s, now));

        // Exceeding capacity floors at 0
        when(jdbcTemplate.queryForObject(contains("FROM waitlist"), eq(Integer.class), eq(5001L), eq(now), eq(99L), eq(99L)))
                .thenReturn(4);
        assertEquals(0, capacity.available(s, now, 99L));

        when(jdbcTemplate.queryForObject(contains("SELECT EXISTS"), eq(Boolean.class), eq(1003L), eq(5001L), eq(now)))
                .thenReturn(true);
        assertTrue(capacity.hasGroupHold(5001L, 1003L, now));
    }

    @Test
    void stockServiceWarmsUpOnMissAndRestoresOnRollbackOnly() {
        ScheduleStockService stock = new ScheduleStockService(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        // First call returns -1 (cold cache), warm() called, retry returns 1
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenReturn(-1L)
                .thenReturn(1L)
                .thenReturn(1L);

        TransactionSynchronizationManager.initSynchronization();
        assertTrue(stock.tryDeduct(5001L, 16));
        verify(valueOps).setIfAbsent("schedule:stock:5001", "16");

        List<TransactionSynchronization> syncs = TransactionSynchronizationManager.getSynchronizations();
        assertEquals(1, syncs.size());

        // Simulate rollback -> FINISH Lua must be invoked with rollback flag "1"
        syncs.get(0).afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of("schedule:stock:5001", "schedule:stock-inflight:5001")),
                anyString(), eq("1"));
    }

    @Test
    void stockServiceHandlesCommitReleaseReadAndReconcile() {
        ScheduleStockService stock = new ScheduleStockService(redisTemplate);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenReturn(0L); // exhausted
        assertFalse(stock.tryDeduct(5001L, 0));

        // Commit path -> FINISH called with "0"
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any()))
                .thenReturn(1L)
                .thenReturn(1L);
        TransactionSynchronizationManager.initSynchronization();
        assertTrue(stock.tryDeduct(5001L, 5));
        TransactionSynchronizationManager.getSynchronizations().get(0)
                .afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        verify(redisTemplate).execute(any(RedisScript.class),
                eq(List.of("schedule:stock:5001", "schedule:stock-inflight:5001")),
                anyString(), eq("0"));

        // Read & parse
        when(valueOps.get("schedule:stock:5001")).thenReturn("14", null, "bad");
        assertEquals(14, stock.read(5001L));
        assertNull(stock.read(5001L));
        assertNull(stock.read(5001L));

        // Release & reconcile
        stock.release(5001L);
        verify(valueOps).increment("schedule:stock:5001");
        stock.release(5001L, 10);
        stock.releaseGroupSeats(5001L, 10, 2);

        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenReturn(1L);
        assertEquals(1, stock.reconcile(5001L, "13", 14, 3, 300_000L));
    }
}
