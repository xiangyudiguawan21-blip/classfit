package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 退款单表（refund_record）
 */
@Data
@TableName("refund_record")
public class RefundRecord {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String refundNo;
    private Long paymentOrderId;
    private Long bookingId;
    private Long cardId;
    private Long userId;
    private BigDecimal amount;
    private String reason;
    /** 0处理中 1成功 2失败 */
    private Integer status;
    /** 1模拟退款 2微信退款（预留） */
    private Integer channel;
    private LocalDateTime refundTime;
    private String failReason;
    private Long operatorId;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
