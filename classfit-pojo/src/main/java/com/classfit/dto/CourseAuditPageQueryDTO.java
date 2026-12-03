package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class CourseAuditPageQueryDTO extends PageQueryDTO {
    private Integer auditStatus; // 默认查 1(待审核)
    private Long coachId;
    private String keyword;
    private Integer type;
}