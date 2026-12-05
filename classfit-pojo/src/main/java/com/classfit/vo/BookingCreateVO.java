package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 提交约课订单（3.4.2）
 */
@Data
public class BookingCreateVO {
    private String bookingId;
    private String orderNo;
    private Integer status;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal payAmount;
    private BigDecimal couponDiscount;
    private Integer deductCredits;
    private Boolean needPay;
    private String paymentOrderNo;
    private LocalDateTime expireTime;
    private Integer remain;
    private String scheduleId;
}
