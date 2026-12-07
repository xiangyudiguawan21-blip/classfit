package com.classfit.support;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
public class NotificationOutbox {
    public static final String TOPIC = "notification.deliver";
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("MM月dd日 HH:mm");
    private static final DateTimeFormatter EVENT_KEY_TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public void bookingConfirmed(Long userId, Long bookingId, LocalDateTime start) {
        Message message = new Message(userId, 5, "预约成功",
                start == null ? "您的团课预约已确认，请留意课表。"
                        : "您已预约 " + start.format(DISPLAY) + " 的团课，请提前到店。",
                "booking", bookingId, "BOOKING_RESULT", start);
        enqueue("notify:booking:confirmed:" + bookingId, message);
    }

    public void bookingCancelled(Long userId, Long bookingId, String content) {
        enqueue("notify:booking:cancelled:" + bookingId, new Message(userId, 3, "预约已取消", content,
                "booking", bookingId, "BOOKING_RESULT", null));
    }

    public void paymentDeadlineChanged(long userId, long bookingId, LocalDateTime deadline) {
        enqueue("notify:booking:deadline:" + bookingId + ":" + deadline.format(EVENT_KEY_TIME),
                new Message(userId, 5, "支付截止时间提前",
                        "课程时间调整，支付截止提前至 " + deadline.format(DISPLAY) + "，请及时支付。",
                        "booking", bookingId, "BOOKING_RESULT", deadline));
    }

    public void waitlistPromoted(Long userId, Long waitlistId, LocalDateTime expiry) {
        enqueue("notify:waitlist:promoted:" + waitlistId,
                new Message(userId, 2, "候补递补成功", "团课已有空位，请在 " + expiry.format(DISPLAY) + " 前确认预约。",
                        "waitlist", waitlistId, "WAITLIST_CALL", expiry));
    }

    public void refunded(Long userId, Long refundId, String refundNo) {
        enqueue("notify:refund:success:" + refundId,
                new Message(userId, 6, "退款成功", "退款单 " + refundNo + " 已完成，请查看预约退款结果。",
                        "refund", refundId, "REFUND_RESULT", null));
    }

    public void classReminder(Long userId, Long bookingId, String courseName, LocalDateTime start) {
        enqueue("notify:remind:" + bookingId + ":" + start.format(EVENT_KEY_TIME),
                new Message(userId, 1, "开课提醒", courseName + " 将于 " + start.format(DISPLAY) + " 开课，请提前到店。",
                        "booking", bookingId, "CLASS_REMIND", start));
    }

    private void enqueue(String eventId, Message message) {
        jdbc.update("""
                INSERT INTO mq_outbox (id, event_id, topic, event_type, biz_type, biz_id, payload)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE event_id = event_id
                """, IdWorker.getId(), eventId, TOPIC, "NOTIFICATION", message.bizType(), message.bizId(), encode(message));
    }

    public String encode(Message message) {
        try {
            return json.writeValueAsString(message);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("消息事件序列化失败", ex);
        }
    }

    public Message decode(String payload) {
        try {
            return json.readValue(payload, Message.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("消息事件格式不合法", ex);
        }
    }

    public record Message(Long userId, int type, String title, String content, String bizType, Long bizId,
                          String subscriptionTemplate, LocalDateTime time) {}
}
