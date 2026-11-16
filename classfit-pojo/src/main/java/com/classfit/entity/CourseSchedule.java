package com.classfit.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("course_schedule")
public class CourseSchedule {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long venueId;
    private Long courseId;
    private Long coachId;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime saleTime;
    private Integer capacity;
    private Integer bookedCount;
    private Integer waitlistCount;
    private BigDecimal price;
    private Integer status;

    @Version
    private Integer version;

    private String remark;
    @TableLogic
    private Integer deleted;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}