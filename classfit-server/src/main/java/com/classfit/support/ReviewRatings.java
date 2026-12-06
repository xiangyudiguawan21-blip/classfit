package com.classfit.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ReviewRatings {
    public static final String TOPIC = "review.rating.recalculate";

    private final JdbcTemplate jdbc;

    public void enqueue(Long reviewId) {
        jdbc.update("""
                INSERT INTO mq_outbox (id, event_id, topic, event_type, biz_type, biz_id, payload)
                VALUES (?, ?, ?, ?, 'review', ?, JSON_OBJECT('reviewId', ?))
                """, IdWorker.getId(), UUID.randomUUID().toString(), TOPIC, TOPIC, reviewId, reviewId.toString());
    }

    public Summary course(Long courseId) {
        return read("""
                SELECT COALESCE(ROUND(AVG(rating), 2), 5.00), COUNT(*)
                FROM review WHERE course_id = ? AND status = 1 AND deleted = 0
                """, courseId);
    }

    public Summary coach(Long coachId) {
        return read("""
                SELECT COALESCE(ROUND(AVG(rating), 2), 5.00), COUNT(*)
                FROM review WHERE coach_id = ? AND status = 1 AND deleted = 0
                """, coachId);
    }

    private Summary read(String sql, Long id) {
        return jdbc.queryForObject(sql, (rs, rowNum) -> new Summary(rs.getBigDecimal(1), rs.getInt(2)), id);
    }

    public record Summary(BigDecimal rating, int count) {}
}
