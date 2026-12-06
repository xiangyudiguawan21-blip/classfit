package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class ReviewVO {
    private ReviewVO() {}

    public record Submitted(Long reviewId, Long bookingId, int rating, int status, int pointsEarned,
                            LocalDateTime createTime) {}

    public record PublicItem(Long id, String nickname, String avatarUrl, int rating, String content, List<String> tags,
                             boolean anonymous, String courseName, String coachName, LocalDateTime createTime,
                             boolean isMine) {}

    public record MineItem(Long id, Long bookingId, String courseName, String coachName, int rating, String content,
                           List<String> tags, int status, LocalDateTime createTime, String hiddenReason) {}

    public record AdminItem(Long id, Long bookingId, Long userId, String nickname, String courseName, String coachName,
                            int rating, String content, List<String> tags, int status, boolean riskFlag,
                            LocalDateTime createTime) {}

    public record Audited(Long id, int status, LocalDateTime publishedTime, BigDecimal courseRatingUpdated,
                          BigDecimal coachRatingUpdated) {}
}
