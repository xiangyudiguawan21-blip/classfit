package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 取消预约（3.4.5）
 */
@Data
public class BookingCancelVO {
    private String bookingId;
    private Integer status;
    private Integer liabilityType;
    private LocalDateTime cancelTime;
    private BigDecimal cancelPenalty;
    private BigDecimal refundAmount;
    private Integer refundCredits;
    private Boolean couponReturned;
    private Integer pointsDeducted;
    private String refundNo;
    private Integer refundStatus;
    private String ruleName;
    private Boolean waitlistNotified;
}
