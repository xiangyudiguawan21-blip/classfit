package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class ScheduleStatusDTO {
    @NotNull(message = "场次ID不能为空")
    private Long id;

    @NotNull(message = "目标状态不能为空")
    private Integer status; // 1 恢复可约 / 4 取消

    @NotNull(message = "版本号不能为空")
    private Integer version;

    @NotNull(message = "变更原因不能为空")
    private String reason;
}