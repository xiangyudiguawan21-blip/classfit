package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ScheduleStatusDTO {
    @NotNull(message = "场次ID不能为空")
    private Long id;

    @NotNull(message = "目标状态不能为空")
    private Integer status; // 1 恢复可约 / 4 取消

    @NotNull(message = "版本号不能为空")
    private Integer version;

    /**
     * 变更原因，≤200 字符；取消场次（status=4）时必填，恢复可约时可省略
     */
    @Size(max = 200, message = "变更原因不能超过200字符")
    private String reason;
}