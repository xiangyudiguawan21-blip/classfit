package com.classfit.job;

import com.classfit.support.ReviewRatings;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
public class ReviewRatingJob {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final ReviewRatings ratings;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.review-rating-delay:5000}")
    public void recalculatePending() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Event> pending = jdbc.query("""
                SELECT o.id, r.course_id, r.coach_id FROM mq_outbox o JOIN review r ON r.id = o.biz_id
                WHERE o.topic = ? AND o.status = 0 AND o.deleted = 0
                  AND (o.next_retry_time IS NULL OR o.next_retry_time <= ?)
                ORDER BY o.id LIMIT 100
                """, (rs, rowNum) -> new Event(rs.getLong(1), rs.getLong(2), rs.getLong(3)), ReviewRatings.TOPIC, now);
        for (Event event : pending) {
            try {
                transactions.executeWithoutResult(status -> recalculate(event, now));
            } catch (RuntimeException ex) {
                log.warn("评价评分重算失败 eventId={}", event.id(), ex);
                jdbc.update("""
                        UPDATE mq_outbox SET status = CASE WHEN retry_count + 1 >= 3 THEN 2 ELSE 0 END,
                            retry_count = retry_count + 1, next_retry_time = ?, error_msg = '评价评分重算失败'
                        WHERE id = ? AND status = 0
                        """, now.plusMinutes(1), event.id());
            }
        }
    }

    private void recalculate(Event event, LocalDateTime now) {
        int claimed = jdbc.update("""
                UPDATE mq_outbox SET status = 1, sent_time = ?, error_msg = ''
                WHERE id = ? AND topic = ? AND status = 0 AND deleted = 0
                """, now, event.id(), ReviewRatings.TOPIC);
        if (claimed != 1) {
            return;
        }

        // 先锁评分目标，再读取聚合快照，避免不同实例用较旧的聚合结果覆盖新结果。
        var course = jdbc.queryForList("SELECT id FROM course WHERE id = ? AND deleted = 0 FOR UPDATE",
                Long.class, event.courseId());
        var coach = jdbc.queryForList("SELECT id FROM coach WHERE id = ? AND deleted = 0 FOR UPDATE",
                Long.class, event.coachId());
        if (!course.isEmpty()) {
            var result = ratings.course(event.courseId());
            jdbc.update("UPDATE course SET avg_rating = ?, review_count = ? WHERE id = ?",
                    result.rating(), result.count(), event.courseId());
        }
        if (!coach.isEmpty()) {
            var result = ratings.coach(event.coachId());
            jdbc.update("UPDATE coach SET rating = ?, review_count = ? WHERE id = ?",
                    result.rating(), result.count(), event.coachId());
        }
    }

    private record Event(long id, long courseId, long coachId) {}
}
