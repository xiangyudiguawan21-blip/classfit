package com.classfit.dto;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 小程序课程列表查询（3.2.3）
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CourseListQueryDTO extends PageQueryDTO {
    private Integer type;
    private Integer difficulty;
    private String keyword;
    private BigDecimal minRating;
    /** rating / hot / default */
    private String sortBy;
}
