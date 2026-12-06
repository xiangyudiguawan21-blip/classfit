package com.classfit.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.classfit.config.WechatNotificationProperties;
import com.classfit.config.WechatNotificationProperties.Template;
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
public class WechatSubscriptionDelivery {
    private static final String TOPIC = "notification.wechat";
    private final WechatNotificationProperties settings;
    private final WechatSubscriptionClient client;
    private final NotificationOutbox outbox;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public void enqueue(Long notificationId, NotificationOutbox.Message message) {
        if (template(message) == null) {
            return;
        }
        jdbc.update("""
                INSERT INTO mq_outbox (id, event_id, topic, event_type, biz_type, biz_id, payload)
                VALUES (?, ?, ?, 'WECHAT_SUBSCRIPTION', ?, ?, ?)
                """, IdWorker.getId(), "notify:wechat:" + notificationId, TOPIC, message.bizType(),
                message.bizId(), outbox.encode(message));
    }

    @Scheduled(fixedDelayString = "${classfit.job.wechat-notification-delay:5000}")
    public void sendPending() {
        if (!enabled()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        var pending = jdbc.query("""
                SELECT id, payload FROM mq_outbox WHERE topic = ? AND status = 0 AND deleted = 0
                  AND (next_retry_time IS NULL OR next_retry_time <= ?)
                ORDER BY id LIMIT 20
                """, (rs, row) -> new Event(rs.getLong(1), rs.getString(2)), TOPIC, now);
        for (Event event : pending) {
            try {
                deliver(event);
            } catch (RuntimeException ex) {
                // HTTP exceptions can include the access token in their URL, so only log the event ID.
                log.warn("微信通知准备失败 eventId={}", event.id());
                jdbc.update("""
                        UPDATE mq_outbox SET status = CASE WHEN retry_count + 1 >= 3 THEN 2 ELSE 0 END,
                            retry_count = retry_count + 1, next_retry_time = ?, error_msg = '微信通知准备失败'
                        WHERE id = ? AND status = 0
                        """, now.plusMinutes(1), event.id());
            }
        }
    }

    private void deliver(Event event) {
        NotificationOutbox.Message message = outbox.decode(event.payload());
        Template template = template(message);
        if (template == null || outOfDate(message)) {
            skipped(event.id());
            return;
        }
        String openid = jdbc.query("""
                SELECT u.openid, s.status FROM user u
                JOIN user_subscribe s ON s.user_id = u.id AND s.template_id = ? AND s.deleted = 0
                WHERE u.id = ? AND u.deleted = 0 AND u.status = 1
                ORDER BY s.id DESC LIMIT 1
                """,
                rs -> rs.next() && rs.getInt(2) == 1 ? rs.getString(1) : null,
                message.subscriptionTemplate(), message.userId());
        // 演示登录生成的 wx_ 开头标识不能用于微信投递。
        if (openid == null || openid.isBlank() || openid.startsWith("wx_")) {
            skipped(event.id());
            return;
        }
        String token = client.token();
        Long subscriptionId = transactions.execute(status -> reserve(event.id(), message));
        if (subscriptionId == null) {
            return;
        }
        try {
            int code = client.send(token, openid, template, message);
            if (code == 0) {
                jdbc.update("UPDATE mq_outbox SET status = 1, sent_time = ?, error_msg = '' WHERE id = ?",
                        LocalDateTime.now(clock), event.id());
            } else if (code >= 0) {
                transactions.executeWithoutResult(status -> {
                    if (code != 43101) {
                        restore(subscriptionId, event.id());
                    }
                    jdbc.update("UPDATE mq_outbox SET error_msg = ? WHERE id = ?",
                            "微信拒绝发送，错误码 " + code, event.id());
                });
            }
        } catch (RuntimeException ex) {
            // The remote outcome is unknown; do not resend or release this one-time authorization.
            log.warn("微信订阅消息投递结果未知 eventId={}", event.id());
        }
    }

    private Long reserve(Long eventId, NotificationOutbox.Message message) {
        int claimed = jdbc.update("""
                UPDATE mq_outbox SET status = 2, error_msg = '微信投递结果未知'
                WHERE id = ? AND status = 0 AND deleted = 0
                """, eventId);
        if (claimed != 1) {
            return null;
        }
        var authorizations = jdbc.query("""
                SELECT id, status FROM user_subscribe
                WHERE user_id = ? AND template_id = ? AND deleted = 0 ORDER BY id DESC LIMIT 1 FOR UPDATE
                """, (rs, row) -> new Authorization(rs.getLong(1), rs.getInt(2)),
                message.userId(), message.subscriptionTemplate());
        if (authorizations.isEmpty() || authorizations.get(0).status() != 1 || outOfDate(message)) {
            jdbc.update("UPDATE mq_outbox SET status = 1, sent_time = ?, error_msg = '仅发送站内消息' WHERE id = ?",
                    LocalDateTime.now(clock), eventId);
            return null;
        }
        long subscriptionId = authorizations.get(0).id();
        jdbc.update("UPDATE user_subscribe SET status = 0, remark = ? WHERE id = ?", consumed(eventId), subscriptionId);
        return subscriptionId;
    }

    private void restore(Long subscriptionId, Long eventId) {
        jdbc.update("UPDATE user_subscribe SET status = 1, remark = 'accept' WHERE id = ? AND status = 0 AND remark = ?",
                subscriptionId, consumed(eventId));
    }

    private String consumed(Long eventId) {
        return "consumed:notification:" + eventId;
    }

    private void skipped(Long eventId) {
        jdbc.update("""
                UPDATE mq_outbox SET status = 1, sent_time = ?, error_msg = '仅发送站内消息'
                WHERE id = ? AND status = 0
                """, LocalDateTime.now(clock), eventId);
    }

    private boolean outOfDate(NotificationOutbox.Message message) {
        return (message.type() == 1 || message.type() == 2) && message.time() != null
                && !message.time().isAfter(LocalDateTime.now(clock));
    }

    private Template template(NotificationOutbox.Message message) {
        if (!enabled() || message.subscriptionTemplate() == null) {
            return null;
        }
        Template template = settings.getTemplates().get(message.subscriptionTemplate());
        return template == null || template.getId() == null || template.getId().isBlank()
                || template.getFields().isEmpty() ? null : template;
    }

    private boolean enabled() {
        return settings.isEnabled() && settings.getAppId() != null && !settings.getAppId().isBlank()
                && settings.getAppSecret() != null && !settings.getAppSecret().isBlank();
    }

    private record Event(Long id, String payload) {}

    private record Authorization(Long id, int status) {}
}
