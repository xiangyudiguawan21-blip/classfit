package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 课程审核返回体（4.15.2）
 */
@Data
public class CourseAuditVO {
    private String courseId;
    private Integer auditStatus;
    private Integer status;
    private String auditRemark;
    private LocalDateTime auditTime;
    private LocalDateTime publishTime;
    private Integer version;
}
