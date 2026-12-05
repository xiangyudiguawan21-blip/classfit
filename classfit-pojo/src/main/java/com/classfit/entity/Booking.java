package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 预约单表（booking）
 * active_flag 为 STORED 生成列，严禁 INSERT/UPDATE 写入（铁律3，否则 MySQL Error 3105）
 */
@Data
@TableName("booking")
public class Booking {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String orderNo;
    private Long userId;
    private Long scheduleId;
    private Long venueId;
    private Long courseId;
    private Long coachId;
    private Long cardId;
    private Long userCouponId;
    /** 0待支付 1已确认 2已取消 3已完成 4已爽约 5退款中 6已退款 */
    private Integer status;
    private BigDecimal totalAmount;
    private BigDecimal discountAmount;
    private BigDecimal payAmount;
    private Integer pointsEarned;
    /** 待支付截止时间：下单事务固化 MIN(create_time+15min, 下单当时 start_time)，v2.0-r3 */
    private LocalDateTime payExpireTime;
    private LocalDateTime cancelTime;
    /** 1用户 2系统 3管理员 */
    private Integer cancelSource;
    private BigDecimal cancelPenalty;
    private String cancelReason;
    /** 下单锁定的取消规则快照 JSON（String 存储） */
    private String cancelRuleSnapshot;
    /** 0用户常规 1教练取消免责 2课程下架免责 3不可抗力免责 */
    private Integer liabilityType;
    private String checkinCode;
    private LocalDateTime checkinTime;
    /** 1常规核销 2异常补核销 */
    private Integer checkinType;
    private String checkinReason;
    private Long checkinBy;
    /** 1小程序 2Web 3Agent */
    private Integer source;
    private String agentSessionId;
    /** STORED 生成列：只读，严禁写入 */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Integer activeFlag;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
