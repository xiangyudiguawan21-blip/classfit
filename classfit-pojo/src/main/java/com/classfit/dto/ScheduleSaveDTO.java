package com.classfit.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class ScheduleSaveDTO {
    private Long id;
    private Integer version; // 编辑必传

    @NotNull(message = "场馆ID不能为空")
    private Long venueId;

    @NotNull(message = "课程ID不能为空")
    private Long courseId;

    @NotNull(message = "教练ID不能为空")
    private Long coachId;

    @NotNull(message = "开课时间不能为空")
    private LocalDateTime startTime;

    @NotNull(message = "下课时间不能为空")
    private LocalDateTime endTime;

    @NotNull(message = "开售时间不能为空")
    private LocalDateTime saleTime;

    @NotNull(message = "容量不能为空")
    @Min(value = 1, message = "容量需在 1~200 之间")
    @Max(value = 200, message = "容量需在 1~200 之间")
    private Integer capacity;

    @NotNull(message = "价格不能为空")
    @DecimalMin(value = "0.00", message = "价格不能为负")
    private BigDecimal price;

    private Integer status;
    private String remark;
}
