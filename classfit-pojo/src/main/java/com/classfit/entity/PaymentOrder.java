package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 支付单表（payment_order）
 */
@Data
@TableName("payment_order")
public class PaymentOrder {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String orderNo;
    private Long userId;
    /** 1购卡 2约课补差 3拼团 */
    private Integer bizType;
    private Long bizId;
    private BigDecimal amount;
    /** 1模拟支付 2微信支付（预留） */
    private Integer channel;
    /** 0待支付 1已支付 2已关闭 3已退款 */
    private Integer status;
    private String transactionNo;
    private LocalDateTime payTime;
    private LocalDateTime closeTime;
    private BigDecimal refundAmount;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
