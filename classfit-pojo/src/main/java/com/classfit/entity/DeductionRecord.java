package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 扣费流水表（deduction_record）
 */
@Data
@TableName("deduction_record")
public class DeductionRecord {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long cardId;
    private Long bookingId;
    /** 1扣次 2退次 3扣费 4退款 5冻结惩罚 6购卡入账 */
    private Integer type;
    private BigDecimal amount;
    private Integer credits;
    private Integer balanceCredits;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
