package com.classfit.job;

import com.classfit.entity.CourseSchedule;
import com.classfit.entity.OperationLog;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.support.CheckinWindow;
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
public class BookingNoShowJob {
    private final CourseScheduleMapper schedules;
    private final OperationLogMapper logs;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.no-show-delay:60000}")
    public void settleNoShows() {
        LocalDateTime cutoff = CheckinWindow.noShowStartCutoff(LocalDateTime.now(clock));
        var bookings = jdbc.query("""
                SELECT b.id, b.schedule_id, b.user_id
                FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                WHERE b.deleted = 0 AND b.status = 1 AND b.checkin_time IS NULL
                  AND s.deleted = 0 AND s.status != 4 AND s.start_time < ?
                ORDER BY s.start_time, b.id LIMIT 200
                """, (rs, row) -> new Candidate(rs.getLong(1), rs.getLong(2), rs.getLong(3)), cutoff);

        for (Candidate booking : bookings) {
            try {
                transactions.executeWithoutResult(status -> settle(booking));
            } catch (RuntimeException ex) {
                log.warn("爽约结算失败 bookingId={}", booking.bookingId(), ex);
            }
        }
    }

    private void settle(Candidate booking) {
        CourseSchedule schedule = schedules.selectByIdForUpdate(booking.scheduleId());
        LocalDateTime now = LocalDateTime.now(clock);
        if (schedule == null || schedule.getStatus() == 4
                || !now.isAfter(CheckinWindow.makeupEndsAt(schedule.getStartTime()))) {
            return;
        }
        // 与核销、取消保持场次在前、预约在后的锁顺序。只有成功推进一次才扣分。
        int updated = jdbc.update("""
                UPDATE booking SET status = 4
                WHERE id = ? AND deleted = 0 AND status = 1 AND checkin_time IS NULL
                """, booking.bookingId());
        if (updated != 1) {
            return;
        }
        var scores = jdbc.queryForList("SELECT credit_score FROM user WHERE id = ? AND deleted = 0 FOR UPDATE",
                Integer.class, booking.userId());
        if (scores.isEmpty()) {
            return;
        }
        LocalDateTime recentSince = now.minusDays(30);
        Integer recent = jdbc.queryForObject("""
                SELECT COUNT(*) FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                WHERE b.user_id = ? AND b.status = 4 AND b.deleted = 0 AND s.start_time >= ? AND s.start_time <= ?
                """, Integer.class, booking.userId(), recentSince, now);
        int after = Math.max(0, scores.get(0) - 10);
        LocalDateTime freezeUntil = recent >= 3 && !schedule.getStartTime().isBefore(recentSince) ? now.plusDays(7) : null;
        jdbc.update("""
                UPDATE user SET credit_score = ?, freeze_until = CASE
                    WHEN ? IS NOT NULL AND (freeze_until IS NULL OR freeze_until < ?) THEN ? ELSE freeze_until END
                WHERE id = ?
                """, after, freezeUntil, freezeUntil, freezeUntil, booking.userId());
        logs.insert(OperationLog.builder().operatorId(0L).operatorRole(0).operatorName("system")
                .action("BOOKING_NO_SHOW").targetType("booking").targetId(booking.bookingId())
                .detail("信用分 %d → %d，近 30 天爽约 %d 次".formatted(scores.get(0), after, recent))
                .createTime(now).build());
    }

    private record Candidate(Long bookingId, Long scheduleId, Long userId) {}
}
