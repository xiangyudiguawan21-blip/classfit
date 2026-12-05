package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 会员卡表（membership_card）
 */
@Data
@TableName("membership_card")
public class MembershipCard {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String cardNo;
    private Long userId;
    private String name;
    /** 1次卡 2月卡 3年卡 */
    private Integer type;
    /** 总次数，0 表示不限次（月/年卡） */
    private Integer totalCredits;
    private Integer usedCredits;
    private BigDecimal price;
    private LocalDateTime validFrom;
    private LocalDateTime validUntil;
    /** 0未生效 1可用 2已用完 3已过期 4已退款 */
    private Integer status;
    @Version
    private Integer version;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
