package com.classfit.job;

import com.classfit.entity.CourseSchedule;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Component
@RequiredArgsConstructor
public class WaitlistExpireJob {
    private final JdbcTemplate jdbc;
    private final CourseScheduleMapper schedules;
    private final ScheduleCapacity capacity;
    private final ScheduleStockService stock;
    private final WaitlistPromotionService promotion;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.waitlist-expire-delay:15000}")
    public void expireHolding() {
        var due = jdbc.query("""
                SELECT id, schedule_id FROM waitlist
                WHERE deleted = 0 AND status = 1 AND converted_booking_id IS NULL AND expire_at < ?
                ORDER BY expire_at, id LIMIT 100
                """, (rs, row) -> new Hold(rs.getLong(1), rs.getLong(2)), LocalDateTime.now(clock));
        for (Hold hold : due) {
            try {
                transactions.executeWithoutResult(status -> expire(hold));
            } catch (RuntimeException ex) {
                log.error("候补锁位超时处理失败 id={}", hold.id(), ex);
            }
        }
    }

    private void expire(Hold hold) {
        CourseSchedule schedule = schedules.selectByIdForUpdate(hold.scheduleId());
        LocalDateTime now = LocalDateTime.now(clock);
        int updated = jdbc.update("""
                UPDATE waitlist SET status = 3
                WHERE id = ? AND deleted = 0 AND status = 1 AND converted_booking_id IS NULL AND expire_at < ?
                """, hold.id(), now);
        if (updated != 1 || schedule == null) {
            return;
        }
        jdbc.update("UPDATE course_schedule SET waitlist_count = GREATEST(waitlist_count - 1, 0) WHERE id = ?",
                hold.scheduleId());
        if (schedule.getStatus() < 3 && schedule.getStartTime().isAfter(now)
                && !promotion.tryPromote(hold.scheduleId())) {
            stock.release(hold.scheduleId(), capacity.available(schedule, now));
        }
    }

    private record Hold(Long id, Long scheduleId) {}
}
