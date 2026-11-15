package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("course")
public class Course {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String name;
    private Integer type;
    private Integer difficulty;
    private Integer durationMinutes;
    private Integer calories;
    private String coverUrl;
    private String description;
    private BigDecimal avgRating;
    private Integer reviewCount;
    private Integer status;
    private Integer sort;
    private Long coachId;
    private Integer auditStatus;
    private LocalDateTime submitTime;
    private LocalDateTime auditTime;
    private Long auditBy;
    private String auditRemark;
    private LocalDateTime publishTime;

    @Version
    private Integer version;

    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}