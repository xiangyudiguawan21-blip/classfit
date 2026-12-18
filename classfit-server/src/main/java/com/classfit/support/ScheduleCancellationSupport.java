package com.classfit.support;

import com.classfit.constant.RedisConstant;
import com.classfit.entity.CourseSchedule;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.service.BookingRefundService;
import com.classfit.service.GroupBuyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 场馆停业或教练停用时的统一场次取消与自动退款联动支撑（DEF-CF-005）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduleCancellationSupport {
    private final CourseScheduleMapper scheduleMapper;
    private final GroupBuyService groupBuyService;
    private final BookingRefundService bookingRefundService;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public int cancelActiveSchedules(List<CourseSchedule> candidates, String reason) {
        if (candidates == null || candidates.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        int cancelledCount = 0;
        for (CourseSchedule candidate : candidates) {
            CourseSchedule locked = scheduleMapper.selectByIdForUpdate(candidate.getId());
            if (locked == null || locked.getStatus() == null || locked.getStatus() >= 3) {
                continue;
            }
            int updated = jdbcTemplate.update(
                    "UPDATE course_schedule SET status = 4, version = version + 1 WHERE id = ? AND status IN (0, 1, 2) AND deleted = 0",
                    locked.getId());
            if (updated != 1) {
                continue;
            }
            groupBuyService.cancelForSchedule(locked.getId(), now);
            jdbcTemplate.update(
                    "UPDATE waitlist SET status = 3, cancel_time = ? WHERE schedule_id = ? AND status IN (0, 1) AND deleted = 0",
                    now, locked.getId());
            jdbcTemplate.update(
                    "UPDATE course_schedule SET waitlist_count = 0 WHERE id = ?", locked.getId());
            bookingRefundService.cancelSchedule(locked.getId(), reason, now);
            scheduleRedisCleanup(locked.getId());
            cancelledCount++;
        }
        return cancelledCount;
    }

    private void scheduleRedisCleanup(Long scheduleId) {
        Runnable cleanup = () -> {
            try {
                stringRedisTemplate.delete(RedisConstant.SCHEDULE_STOCK_KEY + scheduleId);
            } catch (RuntimeException ex) {
                log.warn("场次取消后清理库存缓存失败 scheduleId={}", scheduleId, ex);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    cleanup.run();
                }
            });
        } else {
            cleanup.run();
        }
    }
}
