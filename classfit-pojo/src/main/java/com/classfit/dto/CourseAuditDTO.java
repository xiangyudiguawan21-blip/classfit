package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CourseAuditDTO {
    @NotNull(message = "课程ID不能为空")
    private Long courseId;

    @NotNull(message = "审核结果不能为空")
    private Integer auditStatus; // 2 通过 / 3 驳回

    private String remark; // 驳回时必填

    @NotNull(message = "版本号不能为空")
    private Integer version;
}