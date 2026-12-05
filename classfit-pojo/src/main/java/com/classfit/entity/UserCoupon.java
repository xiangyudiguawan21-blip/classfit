package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户券表（user_coupon）
 */
@Data
@TableName("user_coupon")
public class UserCoupon {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long couponId;
    /** 0未使用 1已使用 2已过期 */
    private Integer status;
    /** 1主动领取 2积分兑换 3系统发放 */
    private Integer source;
    private Long usedBookingId;
    private LocalDateTime receivedAt;
    private LocalDateTime usedAt;
    private LocalDateTime expiredAt;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
