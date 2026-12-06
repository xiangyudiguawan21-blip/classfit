package com.classfit.job;

import com.classfit.entity.Notification;
import com.classfit.mapper.NotificationMapper;
import com.classfit.support.NotificationOutbox;
import com.classfit.support.NotificationUnreadCache;
import com.classfit.support.WechatSubscriptionDelivery;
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
public class NotificationDeliveryJob {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final NotificationMapper notifications;
    private final NotificationOutbox outbox;
    private final NotificationUnreadCache cache;
    private final WechatSubscriptionDelivery wechat;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${classfit.job.notification-delivery-delay:5000}")
    public void deliverPending() {
        LocalDateTime now = LocalDateTime.now(clock);
        List<Event> pending = jdbc.query("""
                SELECT id, payload FROM mq_outbox WHERE topic = ? AND status = 0 AND deleted = 0
                  AND (next_retry_time IS NULL OR next_retry_time <= ?)
                ORDER BY id LIMIT 100
                """, (rs, row) -> new Event(rs.getLong(1), rs.getString(2)), NotificationOutbox.TOPIC, now);
        for (Event event : pending) {
            try {
                transactions.executeWithoutResult(status -> deliver(event, LocalDateTime.now(clock)));
            } catch (RuntimeException ex) {
                log.warn("站内消息投递失败 eventId={}", event.id(), ex);
                jdbc.update("""
                        UPDATE mq_outbox SET status = CASE WHEN retry_count + 1 >= 3 THEN 2 ELSE 0 END,
                            retry_count = retry_count + 1, next_retry_time = ?, error_msg = '站内消息投递失败'
                        WHERE id = ? AND status = 0
                        """, now.plusMinutes(1), event.id());
            }
        }
    }

    private void deliver(Event event, LocalDateTime now) {
        int claimed = jdbc.update("""
                UPDATE mq_outbox SET status = 1, sent_time = ?, error_msg = ''
                WHERE id = ? AND topic = ? AND status = 0 AND deleted = 0
                """, now, event.id(), NotificationOutbox.TOPIC);
        if (claimed != 1) {
            return;
        }
        NotificationOutbox.Message message = outbox.decode(event.payload());
        if (message.type() == 1 && !stillNeedsReminder(message, now)) {
            return;
        }

        Notification notification = new Notification();
        notification.setId(event.id());
        notification.setUserId(message.userId());
        notification.setType(message.type());
        notification.setTitle(message.title());
        notification.setContent(message.content());
        notification.setBizType(message.bizType());
        notification.setBizId(message.bizId());
        notification.setIsRead(0);
        notification.setCreateTime(now);
        notifications.insert(notification);
        cache.invalidateAfterCommit(message.userId());
        wechat.enqueue(event.id(), message);
    }

    private boolean stillNeedsReminder(NotificationOutbox.Message message, LocalDateTime now) {
        Long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM booking b JOIN course_schedule s ON s.id = b.schedule_id
                WHERE b.id = ? AND b.user_id = ? AND b.deleted = 0 AND b.status = 1 AND s.deleted = 0
                  AND s.status IN (1,2) AND s.start_time = ? AND s.start_time > ?
                """, Long.class, message.bizId(), message.userId(), message.time(), now);
        return count != null && count > 0;
    }

    private record Event(Long id, String payload) {}
}
