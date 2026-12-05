package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 查询支付单（3.5.2）
 */
@Data
public class PaymentOrderVO {
    private String orderNo;
    private Integer bizType;
    private String bizId;
    private BigDecimal amount;
    private Integer channel;
    private Integer status;
    private LocalDateTime payTime;
    private LocalDateTime createTime;
    private Integer bookingStatus;
    private Integer cardStatus;
    private BigDecimal refundAmount;
    private Integer refundStatus;
    /**
     * 普通约课待支付截止时间：仅 bizType=2 且支付单 status=0、预约 bookingStatus=0 时返回，
     * 取 booking.pay_expire_time（下单固化值）；历史空值按 MIN(create_time+15min, start_time) 兜底。
     */
    private LocalDateTime expireTime;
}
