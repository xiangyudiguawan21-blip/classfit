package com.classfit.job;

import com.classfit.constant.RedisConstant;
import com.classfit.entity.CourseSchedule;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.ScheduleStockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduleLifecycleJob {
    private final CourseScheduleMapper schedules;
    private final ScheduleCapacity capacity;
    private final ScheduleStockService stock;
    private final StringRedisTemplate redis;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.schedule-lifecycle-delay:5000}")
    public void advanceSchedules() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> ids = jdbc.queryForList("""
                SELECT id FROM course_schedule
                WHERE deleted = 0 AND status IN (0, 1, 2)
                  AND (end_time <= ? OR (status = 0 AND sale_time <= ?))
                ORDER BY end_time, id LIMIT 200
                """, Long.class, now, now);
        for (Long id : ids) {
            try {
                transactions.executeWithoutResult(status -> advance(id));
            } catch (RuntimeException ex) {
                log.warn("场次状态定时更新失败 scheduleId={}", id, ex);
            }
        }
    }

    private void advance(Long id) {
        CourseSchedule schedule = schedules.selectByIdForUpdate(id);
        if (schedule == null || schedule.getStatus() >= 3) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!schedule.getEndTime().isAfter(now)) {
            jdbc.update("UPDATE course_schedule SET status = 3, version = version + 1 WHERE id = ?", id);
            redis.delete(RedisConstant.SCHEDULE_STOCK_KEY + id);
        } else if (schedule.getStatus() == 0 && !schedule.getSaleTime().isAfter(now)) {
            int expected = capacity.available(schedule, now);
            stock.warm(id, expected);
            jdbc.update("UPDATE course_schedule SET status = 1, version = version + 1 WHERE id = ?", id);
        }
    }
}
