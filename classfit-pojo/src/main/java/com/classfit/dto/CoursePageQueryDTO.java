package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class CoursePageQueryDTO extends PageQueryDTO {
    private String keyword;
    private Integer type;
    private Integer difficulty;
    private Integer status;
    private Integer auditStatus;
}