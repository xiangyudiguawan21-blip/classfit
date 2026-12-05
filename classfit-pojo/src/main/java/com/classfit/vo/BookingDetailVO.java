package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 预约详情（3.4.4）
 */
@Data
public class BookingDetailVO {
    private String id;
    private String orderNo;
    private Integer status;
    private ScheduleBrief schedule;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal payAmount;
    private String cardId;
    private Integer deductCredits;
    private String userCouponId;
    private String couponName;
    private PaymentBrief payment;
    private String checkinCode;
    private LocalDateTime checkinTime;
    private Integer checkinType;
    private String checkinReason;
    private String checkinBy;
    private LocalDateTime cancelTime;
    private BigDecimal cancelPenalty;
    private List<CancelRuleItem> cancelRuleSnapshot;
    private Integer liabilityType;
    private RefundBrief refund;
    private String remark;
    private LocalDateTime createTime;
    private Boolean canCancel;
    private Boolean canReview;

    @Data
    public static class ScheduleBrief {
        private String id;
        private String courseName;
        private Integer courseType;
        private String coachName;
        private String coachAvatar;
        private String venueName;
        private String venueAddress;
        private LocalDateTime startTime;
        private LocalDateTime endTime;
    }

    @Data
    public static class PaymentBrief {
        private String orderNo;
        private Integer status;
        private Integer channel;
        private LocalDateTime payTime;
    }

    @Data
    public static class RefundBrief {
        private String refundNo;
        private BigDecimal amount;
        private Integer status;
    }

    @Data
    public static class CancelRuleItem {
        private Integer hoursBefore;
        private BigDecimal feeRatio;
        private Integer deductCredits;
    }
}
