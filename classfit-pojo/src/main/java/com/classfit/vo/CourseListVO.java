package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 小程序课程列表项（3.2.3）
 */
@Data
public class CourseListVO {
    private String id;
    private String name;
    private Integer type;
    private Integer difficulty;
    private Integer durationMinutes;
    private String coachId;
    private String coachName;
    private String coverUrl;
    private BigDecimal avgRating;
    private Integer reviewCount;
    private Integer status;
}
