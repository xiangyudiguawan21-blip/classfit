package com.classfit.vo;

import lombok.Data;

/**
 * 新增课程返回体（4.3.2）
 */
@Data
public class CourseSaveVO {
    private String id;
    private String name;
    private Integer auditStatus;
    private String coachId;
    private Integer status;
}
