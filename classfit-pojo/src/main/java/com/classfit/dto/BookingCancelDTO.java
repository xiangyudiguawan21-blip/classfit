package com.classfit.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 取消预约（3.4.5）
 */
@Data
public class BookingCancelDTO {
    @Size(max = 100, message = "取消原因不能超过100字符")
    private String reason;

    /** 是否已确认扣费提示 */
    private Boolean confirmPenalty;
}
