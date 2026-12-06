package com.classfit.job;

import com.classfit.support.NotificationOutbox;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class ClassReminderJob {
    private final JdbcTemplate jdbc;
    private final NotificationOutbox events;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.class-reminder-delay:60000}")
    public void scheduleReminders() {
        LocalDateTime now = LocalDateTime.now(clock);
        var due = jdbc.query("""
                SELECT b.id, b.user_id, c.name, s.start_time FROM booking b
                JOIN course_schedule s ON s.id = b.schedule_id AND s.deleted = 0
                JOIN course c ON c.id = b.course_id AND c.deleted = 0
                WHERE b.deleted = 0 AND b.status = 1 AND s.status IN (1, 2)
                  AND s.start_time > ? AND s.start_time <= ?
                  AND NOT EXISTS (
                      SELECT 1 FROM mq_outbox o
                      WHERE o.event_id = CONCAT('notify:remind:', b.id, ':', DATE_FORMAT(s.start_time,'%Y%m%d%H%i%s'))
                  )
                ORDER BY s.start_time, b.id LIMIT 500
                """, (rs, row) -> new Reminder(rs.getLong(1), rs.getLong(2), rs.getString(3),
                rs.getObject(4, LocalDateTime.class)), now, now.plusMinutes(30));
        due.forEach(item -> events.classReminder(item.userId(), item.bookingId(), item.courseName(), item.startTime()));
    }

    private record Reminder(Long bookingId, Long userId, String courseName, LocalDateTime startTime) {}
}
