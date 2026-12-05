package com.classfit.job;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

import static com.classfit.service.CoachWorkbenchService.POINTS_EVENT;

@Slf4j
@Component
@RequiredArgsConstructor
public class CheckinPointsJob {
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.checkin-points-delay:5000}")
    public void awardPendingPoints() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Long> ids = jdbcTemplate.queryForList("""
                SELECT id FROM mq_outbox
                WHERE topic = ? AND status = 0 AND deleted = 0
                  AND (next_retry_time IS NULL OR next_retry_time <= ?)
                ORDER BY id LIMIT 100
                """, Long.class, POINTS_EVENT, now);
        for (Long id : ids) {
            try {
                transactions.executeWithoutResult(status -> award(id));
            } catch (RuntimeException ex) {
                log.warn("核销积分发放失败，稍后重试 eventId={}", id, ex);
                jdbcTemplate.update("""
                        UPDATE mq_outbox SET retry_count = retry_count + 1, next_retry_time = ?
                        WHERE id = ? AND status = 0
                        """, now.plusMinutes(1), id);
            }
        }
    }

    private void award(Long id) {
        LocalDateTime now = LocalDateTime.now(clock);
        int claimed = jdbcTemplate.update("""
                UPDATE mq_outbox SET status = 1, sent_time = ?
                WHERE id = ? AND topic = ? AND status = 0 AND deleted = 0
                """, now, id, POINTS_EVENT);
        if (claimed == 0) {
            return;
        }

        Award award = jdbcTemplate.queryForObject("""
                SELECT b.id, b.user_id, b.points_earned
                FROM mq_outbox o JOIN booking b ON b.id = o.biz_id WHERE o.id = ?
                """, (rs, rowNum) -> new Award(rs.getLong(1), rs.getLong(2), rs.getInt(3)), id);
        int updated = jdbcTemplate.update("UPDATE user SET points = points + ? WHERE id = ?",
                award.points(), award.userId());
        if (updated != 1) {
            throw new IllegalStateException("找不到核销积分所属用户");
        }
        Integer balance = jdbcTemplate.queryForObject("SELECT points FROM user WHERE id = ?",
                Integer.class, award.userId());
        jdbcTemplate.update("""
                INSERT INTO points_record (id, user_id, type, change_points, balance, biz_type, biz_id, remark)
                VALUES (?, ?, 1, ?, ?, 'booking', ?, '团课核销积分')
                """, IdWorker.getId(), award.userId(), award.points(), balance, award.bookingId());
    }

    private record Award(long bookingId, long userId, int points) {}
}
