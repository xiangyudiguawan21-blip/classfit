package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CourseSaveDTO {
    private Long id;
    private Integer version; // 编辑时必传

    @NotBlank(message = "课程名称不能为空")
    @Size(max = 100, message = "课程名称不能超过100字符")
    private String name;

    @NotNull(message = "课程类型不能为空")
    @Min(value = 1, message = "课程类型需在 1~7 之间")
    @Max(value = 7, message = "课程类型需在 1~7 之间")
    private Integer type;

    @Min(value = 1, message = "难度需在 1~3 之间")
    @Max(value = 3, message = "难度需在 1~3 之间")
    private Integer difficulty;

    @NotNull(message = "时长不能为空")
    @Min(value = 15, message = "课程时长需在 15~180 分钟之间")
    @Max(value = 180, message = "课程时长需在 15~180 分钟之间")
    private Integer durationMinutes;

    @Min(value = 0, message = "卡路里需在 0~2000 之间")
    @Max(value = 2000, message = "卡路里需在 0~2000 之间")
    private Integer calories;

    @Size(max = 255, message = "封面地址不能超过255字符")
    private String coverUrl;

    @Size(max = 2000, message = "课程介绍不能超过2000字符")
    private String description;

    private Integer status;
}
