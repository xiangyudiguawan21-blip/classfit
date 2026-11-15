package com.classfit.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import java.math.BigDecimal;

@Data
public class CourseSaveDTO {
    private Long id;
    private Integer version; // 编辑时必传

    @NotBlank(message = "课程名称不能为空")
    private String name;

    @NotNull(message = "课程类型不能为空")
    private Integer type;

    private Integer difficulty;

    @NotNull(message = "时长不能为空")
    private Integer durationMinutes;

    private Integer calories;
    private String coverUrl;
    private String description;
    private Integer status;
}