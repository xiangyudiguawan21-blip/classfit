package com.classfit.vo;

import java.time.LocalDateTime;
import java.util.Map;

public final class NotificationVO {
    private NotificationVO() {}

    public record Item(Long id, int type, String title, String content, boolean isRead, String bizType, Long bizId,
                       LocalDateTime createTime) {}

    public record Read(int updated, int unreadCount) {}

    public record Unread(int total, Map<Integer, Integer> byType) {}
}
