package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模拟支付返回（3.5.1）
 */
@Data
public class MockPayVO {
    private String orderNo;
    private Integer status;
    private BigDecimal amount;
    private Integer channel;
    private LocalDateTime payTime;
    private Integer bizType;
    private String bookingId;
    private Integer bookingStatus;
    private String cardId;
    private Integer cardStatus;
    private Integer pointsEarned;
}
