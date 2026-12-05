package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 候补递补确认（3.6.4）
 */
@Data
public class WaitlistConfirmVO {
    private String waitlistId;
    private Integer waitlistStatus;
    private String bookingId;
    private String orderNo;
    private Integer bookingStatus;
    private BigDecimal payAmount;
    private Boolean needPay;
    private String paymentOrderNo;
    private Integer remain;
    private LocalDateTime expireAt;
    private LocalDateTime convertedAt;
}
