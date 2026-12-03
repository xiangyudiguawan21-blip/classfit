package com.classfit.vo;

import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CourseAuditPageVO {
    private String id;
    private String name;
    private Integer type;
    private Integer difficulty;
    private Integer durationMinutes;
    private Integer calories;
    private String coverUrl;
    private String description;
    private String coachId;
    private String coachName;
    private Integer status;
    private Integer auditStatus;
    private String auditRemark;
    private LocalDateTime submitTime;
    private LocalDateTime auditTime;
    private LocalDateTime publishTime;
    private Integer version;
    private LocalDateTime createTime;
}