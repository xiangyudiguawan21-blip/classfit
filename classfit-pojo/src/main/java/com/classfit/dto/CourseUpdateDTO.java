package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 编辑课程（4.3.3）：除 id/version 外全部可选，未传保持原值。
 */
@Data
public class CourseUpdateDTO {
    @NotNull(message = "课程ID不能为空")
    private Long id;

    @NotNull(message = "版本号不能为空")
    private Integer version;

    @Size(max = 100, message = "课程名称不能超过100字符")
    private String name;

    @Min(value = 1, message = "课程类型需在 1~7 之间")
    @Max(value = 7, message = "课程类型需在 1~7 之间")
    private Integer type;

    @Min(value = 1, message = "难度需在 1~3 之间")
    @Max(value = 3, message = "难度需在 1~3 之间")
    private Integer difficulty;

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

    /**
     * 0 下架 / 1 上架；上架仍需审核通过（auditStatus=2），否则返回 1602
     */
    private Integer status;
}
