package com.classfit.support;

import com.classfit.entity.CourseSchedule;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class ScheduleCapacity {
    private final JdbcTemplate jdbc;

    public int available(CourseSchedule schedule, LocalDateTime now) {
        return available(schedule, now, null);
    }

    public int available(CourseSchedule schedule, LocalDateTime now, Long excludedWaitlistId) {
        Integer holds = jdbc.queryForObject("""
                SELECT COUNT(*) FROM waitlist
                WHERE schedule_id = ? AND deleted = 0 AND status = 1 AND converted_booking_id IS NULL
                  AND expire_at >= ? AND (? IS NULL OR id <> ?)
                """, Integer.class, schedule.getId(), now, excludedWaitlistId, excludedWaitlistId);
        Integer groups = jdbc.queryForObject("""
                SELECT COUNT(*) FROM group_buy_member m JOIN group_buy g ON m.group_id = g.id
                WHERE g.schedule_id = ? AND g.deleted = 0 AND g.status = 0 AND g.expire_time > ?
                  AND m.deleted = 0 AND m.status = 0 AND m.booking_id IS NULL
                """, Integer.class, schedule.getId(), now);
        return Math.max(0, schedule.getCapacity() - schedule.getBookedCount() - holds - groups);
    }

    public boolean hasGroupHold(long scheduleId, long userId, LocalDateTime now) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM group_buy_member m JOIN group_buy g ON m.group_id = g.id
                WHERE m.user_id = ? AND m.deleted = 0 AND m.status = 0
                  AND g.schedule_id = ? AND g.deleted = 0 AND g.status = 0 AND g.expire_time > ?)
                """, Boolean.class, userId, scheduleId, now));
    }
}
