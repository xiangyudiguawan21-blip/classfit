package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 取消规则表（cancel_rule）：阶梯扣费档位
 */
@Data
@TableName("cancel_rule")
public class CancelRule {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    /** 距开课小时数下限（匹配门槛） */
    private Integer hoursBefore;
    /** 违约金比例 0.00~1.00 */
    private BigDecimal feeRatio;
    /** 是否扣卡次：0否 1是 */
    private Integer deductCredits;
    private Integer sort;
    /** 0停用 1启用 */
    private Integer enabled;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
