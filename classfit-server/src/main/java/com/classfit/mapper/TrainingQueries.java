package com.classfit.mapper;

import com.classfit.vo.TrainingVO.CalendarBooking;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class TrainingQueries {
    private final JdbcTemplate jdbc;

    public record Totals(int bookings, int completed, int minutes, int calories, BigDecimal rating) {}

    public List<CalendarBooking> bookings(long userId, YearMonth month, Long venueId) {
        return jdbc.query("""
                SELECT b.id, c.name, c.type, s.start_time, b.status, h.real_name, v.name
                FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                LEFT JOIN course c ON c.id = b.course_id
                LEFT JOIN coach h ON h.id = b.coach_id
                LEFT JOIN venue v ON v.id = b.venue_id
                WHERE b.user_id = ? AND b.deleted = 0 AND b.status IN (0, 1, 3)
                  AND s.start_time >= ? AND s.start_time < ? AND (? IS NULL OR b.venue_id = ?)
                ORDER BY s.start_time, b.id
                """, (rs, i) -> new CalendarBooking(rs.getString(1), rs.getString(2), rs.getObject(3, Integer.class),
                        rs.getObject(4, LocalDateTime.class), rs.getInt(5), rs.getString(6), rs.getString(7)),
                userId, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay(), venueId, venueId);
    }

    public Totals totals(long userId, YearMonth month) {
        return jdbc.queryForObject("""
                SELECT COUNT(*), COALESCE(SUM(b.status = 3), 0),
                       COALESCE(SUM(CASE WHEN b.status = 3 THEN COALESCE(c.duration_minutes, 0) END), 0),
                       COALESCE(SUM(CASE WHEN b.status = 3
                           THEN COALESCE(NULLIF(c.calories, 0), c.duration_minutes * 7, 0) END), 0),
                       COALESCE(ROUND(AVG(r.rating), 1), 0)
                FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                LEFT JOIN course c ON c.id = b.course_id
                LEFT JOIN review r ON r.booking_id = b.id AND r.user_id = b.user_id
                    AND r.deleted = 0 AND r.status = 1 AND b.status = 3
                WHERE b.user_id = ? AND b.deleted = 0 AND b.status IN (0, 1, 3)
                  AND s.start_time >= ? AND s.start_time < ?
                """, (rs, i) -> new Totals(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getBigDecimal(5)),
                userId, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
    }

    public Integer favoriteType(long userId, YearMonth month) {
        return jdbc.query("""
                SELECT c.type FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                JOIN course c ON c.id = b.course_id
                WHERE b.user_id = ? AND b.deleted = 0 AND b.status = 3
                  AND s.start_time >= ? AND s.start_time < ?
                GROUP BY c.type ORDER BY COUNT(*) DESC, c.type LIMIT 1
                """, rs -> rs.next() ? rs.getInt(1) : null,
                userId, month.atDay(1).atStartOfDay(), month.plusMonths(1).atDay(1).atStartOfDay());
    }

    public int streak(long userId, LocalDate today) {
        return jdbc.queryForObject("""
                WITH training_dates AS (
                    SELECT DISTINCT DATE(s.start_time) AS training_day
                    FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                    WHERE b.user_id = ? AND b.deleted = 0 AND b.status = 3 AND s.start_time < ?
                ), ranked AS (
                    SELECT training_day, ROW_NUMBER() OVER (ORDER BY training_day DESC) AS date_rank
                    FROM training_dates
                )
                SELECT COUNT(*) FROM ranked WHERE DATEDIFF(?, training_day) = date_rank - 1
                """, Integer.class, userId, today.plusDays(1).atStartOfDay(), today);
    }
}
