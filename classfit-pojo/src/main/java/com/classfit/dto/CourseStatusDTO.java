package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CourseStatusDTO {
    @NotNull(message = "课程ID不能为空")
    private Long id;

    @NotNull(message = "状态不能为空")
    private Integer status;

    private String reason;
}