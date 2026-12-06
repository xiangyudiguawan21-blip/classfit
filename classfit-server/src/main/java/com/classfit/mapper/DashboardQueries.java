package com.classfit.mapper;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Repository
@RequiredArgsConstructor
public class DashboardQueries {
    private static final String PAYMENT_RELATIONS = """
            LEFT JOIN booking b ON p.biz_type = 2 AND b.id = p.biz_id AND b.deleted = 0
            LEFT JOIN group_buy g ON p.biz_type = 3 AND g.id = p.biz_id AND g.deleted = 0
            LEFT JOIN course_schedule s ON s.id = g.schedule_id AND s.deleted = 0
            LEFT JOIN membership_card m ON p.biz_type = 1 AND m.id = p.biz_id AND m.deleted = 0
            """;

    private static final String PAYMENT_CONTEXT = """
            AND (m.id IS NOT NULL OR b.id IS NOT NULL OR s.id IS NOT NULL)
            AND (:venueId IS NULL OR b.venue_id = :venueId OR s.venue_id = :venueId)
            """;

    private final NamedParameterJdbcTemplate jdbc;

    public List<BookingDay> bookings(LocalDate from, LocalDate until, Long venueId) {
        return jdbc.query("""
                SELECT DATE(s.start_time) AS day, COUNT(*) AS booked,
                       SUM(b.status = 3 AND b.checkin_time IS NOT NULL) AS checked_in,
                       SUM(b.status = 4) AS no_show
                FROM course_schedule s JOIN booking b ON b.schedule_id = s.id AND b.deleted = 0
                WHERE s.deleted = 0 AND s.status != 4 AND b.status IN (0,1,3,4)
                  AND s.start_time >= :from AND s.start_time < :until
                  AND (:venueId IS NULL OR s.venue_id = :venueId)
                GROUP BY DATE(s.start_time)
                """, range(from, until, venueId), (rs, row) -> new BookingDay(rs.getObject("day", LocalDate.class),
                rs.getInt("booked"), rs.getInt("checked_in"), rs.getInt("no_show")));
    }

    public Capacity capacity(LocalDate from, LocalDate until) {
        return jdbc.queryForObject("""
                SELECT COALESCE(SUM(capacity), 0) AS cap, COALESCE(SUM(booked_count), 0) AS booked
                FROM course_schedule WHERE deleted = 0 AND status != 4 AND start_time >= :from AND start_time < :until
                """, range(from, until, null), (rs, row) -> new Capacity(rs.getInt("cap"), rs.getInt("booked")));
    }

    public List<MoneyDay> revenue(LocalDate from, LocalDate until, Long venueId) {
        return jdbc.query("""
                SELECT DATE(events.happened_at) AS day, SUM(events.amount) AS revenue
                FROM (
                    SELECT p.pay_time AS happened_at, p.amount
                    FROM payment_order p
                """ + PAYMENT_RELATIONS + """
                    WHERE p.deleted = 0 AND p.status IN (1,3) AND p.pay_time >= :from AND p.pay_time < :until
                """ + PAYMENT_CONTEXT + """
                    UNION ALL
                    SELECT r.refund_time AS happened_at, -r.amount
                    FROM refund_record r JOIN payment_order p ON p.id = r.payment_order_id AND p.deleted = 0
                """ + PAYMENT_RELATIONS + """
                    WHERE r.deleted = 0 AND r.status = 1 AND r.refund_time >= :from AND r.refund_time < :until
                """ + PAYMENT_CONTEXT + """
                ) events
                GROUP BY DATE(events.happened_at)
                """, range(from, until, venueId), (rs, row) -> new MoneyDay(rs.getObject("day", LocalDate.class),
                rs.getBigDecimal("revenue")));
    }

    public List<UserDay> users(LocalDate from, LocalDate until, Long venueId) {
        return jdbc.query("""
                SELECT DATE(u.create_time) AS day, COUNT(*) AS new_users
                FROM user u WHERE u.deleted = 0 AND u.role = 0 AND u.create_time >= :from AND u.create_time < :until
                  AND (:venueId IS NULL OR :venueId = (
                      SELECT b.venue_id FROM booking b
                      WHERE b.user_id = u.id AND b.deleted = 0 AND b.status IN (0,1,3,4)
                      ORDER BY b.create_time, b.id LIMIT 1
                  ))
                GROUP BY DATE(u.create_time)
                """, range(from, until, venueId), (rs, row) -> new UserDay(rs.getObject("day", LocalDate.class),
                rs.getInt("new_users")));
    }

    public QueueCounts queues(LocalDateTime now) {
        return jdbc.queryForObject("""
                SELECT
                    (SELECT COUNT(*) FROM waitlist w JOIN course_schedule s ON s.id = w.schedule_id
                     WHERE w.deleted = 0 AND s.deleted = 0 AND s.status IN (0,1,2) AND s.start_time > :now
                       AND (w.status = 0 OR (w.status = 1 AND w.converted_booking_id IS NULL AND w.expire_at > :now))) AS waiting,
                    (SELECT COUNT(*) FROM group_buy g JOIN course_schedule s ON s.id = g.schedule_id
                     WHERE g.deleted = 0 AND s.deleted = 0 AND s.status IN (0,1,2)
                       AND g.status = 0 AND g.expire_time > :now AND s.start_time > :now) AS active_groups,
                    (SELECT COUNT(*) FROM review WHERE deleted = 0 AND status = 0) AS reviews,
                    (SELECT COUNT(*) FROM refund_record WHERE deleted = 0 AND status = 0) AS refunds
                """, new MapSqlParameterSource("now", now),
                (rs, row) -> new QueueCounts(rs.getInt("waiting"), rs.getInt("active_groups"), rs.getInt("reviews"),
                        rs.getInt("refunds")));
    }

    public List<TopRow> top(LocalDate from, LocalDate until, TopOrder sort, int limit) {
        return jdbc.query("""
                WITH eligible_schedules AS (
                    SELECT id, course_id, capacity
                    FROM course_schedule
                    WHERE deleted = 0 AND status != 4 AND start_time >= :from AND start_time < :until
                ), capacities AS (
                    SELECT course_id, SUM(capacity) AS cap
                    FROM eligible_schedules GROUP BY course_id
                ), figures AS (
                    SELECT s.course_id, COUNT(*) AS bookings,
                           SUM(b.status = 3 AND b.checkin_time IS NOT NULL) AS checked_in,
                           COALESCE(SUM(b.pay_amount), 0) AS revenue
                    FROM eligible_schedules s JOIN booking b ON b.schedule_id = s.id AND b.deleted = 0
                    WHERE b.status IN (1,3,4)
                    GROUP BY s.course_id
                )
                SELECT c.id, c.name, c.type, c.avg_rating, f.bookings, f.checked_in, f.revenue, cap.cap
                FROM figures f JOIN course c ON c.id = f.course_id AND c.deleted = 0
                JOIN capacities cap ON cap.course_id = f.course_id
                ORDER BY
                """ + sort.sql + " DESC, c.id ASC LIMIT :limit",
                range(from, until, null).addValue("limit", limit),
                (rs, row) -> new TopRow(rs.getLong("id"), rs.getString("name"), rs.getInt("type"),
                        rs.getInt("bookings"), rs.getInt("checked_in"), rs.getBigDecimal("revenue"),
                        rs.getBigDecimal("avg_rating"), rs.getInt("cap")));
    }

    private MapSqlParameterSource range(LocalDate from, LocalDate until, Long venueId) {
        return new MapSqlParameterSource("from", from.atStartOfDay()).addValue("until", until.atStartOfDay())
                .addValue("venueId", venueId, java.sql.Types.BIGINT);
    }

    public enum TopOrder {
        BOOKING("f.bookings"), REVENUE("f.revenue"), RATING("c.avg_rating");

        private final String sql;

        TopOrder(String sql) {
            this.sql = sql;
        }
    }

    public record BookingDay(LocalDate day, int booked, int checkedIn, int noShow) {}
    public record MoneyDay(LocalDate day, BigDecimal revenue) {}
    public record UserDay(LocalDate day, int count) {}
    public record Capacity(int capacityTotal, int bookedTotal) {}
    public record QueueCounts(int waiting, int groups, int reviews, int refunds) {}
    public record TopRow(Long id, String name, int type, int bookings, int checkedIn, BigDecimal revenue,
                         BigDecimal rating, int capacity) {}
}
