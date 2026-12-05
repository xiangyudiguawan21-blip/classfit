package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 候补表（waitlist）
 * active_flag 为 STORED 生成列，严禁 INSERT/UPDATE 写入
 */
@Data
@TableName("waitlist")
public class Waitlist {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long scheduleId;
    /** 入队序号（展示用，实时排位以 Redis ZSet 为准） */
    private Integer position;
    /** 0候补中 1已递补 2已取消 3已过期 */
    private Integer status;
    private LocalDateTime notifiedAt;
    /** 递补确认截止：MIN(notified_at+10min, schedule.start_time) */
    private LocalDateTime expireAt;
    private Long convertedBookingId;
    private LocalDateTime cancelTime;
    /** STORED 生成列：只读，严禁写入 */
    @TableField(insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private Integer activeFlag;
    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
