package com.classfit.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 编辑场次（4.5.3）：id/version 必填，其余可选、未传保持原值。
 * 按文档，编辑不接收 venueId/courseId/status —— 状态只能走 PUT /admin/schedule/status。
 */
@Data
public class ScheduleUpdateDTO {
    @NotNull(message = "场次ID不能为空")
    private Long id;

    @NotNull(message = "版本号不能为空")
    private Integer version;

    @Min(value = 1, message = "容量需在 1~200 之间")
    @Max(value = 200, message = "容量需在 1~200 之间")
    private Integer capacity;

    @DecimalMin(value = "0.00", message = "价格不能为负")
    private BigDecimal price;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private LocalDateTime saleTime;

    private Long coachId;
}
