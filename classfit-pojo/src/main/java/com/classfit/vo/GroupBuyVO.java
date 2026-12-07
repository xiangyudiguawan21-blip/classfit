package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public final class GroupBuyVO {
    private GroupBuyVO() {}

    public record Participation(String groupBuyId, String memberId, String scheduleId,
                                BigDecimal groupPrice, BigDecimal originPrice, int minMembers,
                                int joinedCount, int paidCount, int status, boolean grouped,
                                String bookingId, String orderNo, LocalDateTime expireTime,
                                LocalDateTime payExpireTime, int memberStatus, boolean needPay,
                                String paymentOrderId, String paymentOrderNo, BigDecimal payAmount) {}

    public record Member(String memberId, String userId, String nickname, String avatarUrl,
                         boolean isCreator, int status, boolean paid, String paymentOrderId,
                         String paymentOrderNo, LocalDateTime payExpireTime, String bookingId, LocalDateTime joinedAt) {}

    public record Detail(String id, String scheduleId, String courseName, String coachName, String venueName,
                         LocalDateTime startTime, BigDecimal originPrice, BigDecimal groupPrice, int minMembers,
                         int joinedCount, int paidCount, int status, LocalDateTime expireTime, int remainSeconds,
                         String bookingId, List<Member> members) {}

    @Data
    public static class MyGroupRow {
        private String groupBuyId;
        private String scheduleId;
        private String courseName;
        private LocalDateTime startTime;
        private BigDecimal groupPrice;
        private Integer minMembers;
        private Integer joinedCount;
        private Integer status;
        private String role;
        private LocalDateTime expireTime;
        private String bookingId;
        private BigDecimal refundAmount;
        private Integer refundStatus;
    }

    @Data
    public static class OpenGroupRow {
        private String groupBuyId;
        private String creatorNickname;
        private String creatorAvatar;
        private Integer joinedCount;
        private Integer minMembers;
        private BigDecimal groupPrice;
        private Integer remainSeconds;
        private LocalDateTime expireTime;
        private Boolean joined;
    }
}
