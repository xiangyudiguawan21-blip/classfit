package com.classfit.vo;

import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class CoursePageVO {
    private String id;
    private String name;
    private Integer type;
    private Integer difficulty;
    private Integer durationMinutes;
    private BigDecimal price;
    private BigDecimal avgRating;
    private Integer reviewCount;
    private Integer status;
    private Integer auditStatus;
    private String auditRemark;
    private String coachId;
    private String coachName;
    private LocalDateTime publishTime;
    private Integer scheduleCount;
    private LocalDateTime createTime;
    private Integer version;
}