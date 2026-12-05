package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 约课预结算（3.4.1）
 */
@Data
public class BookingPreviewDTO {
    @NotNull(message = "场次ID不能为空")
    private Long scheduleId;

    private Long cardId;

    private Long userCouponId;

    private Integer quantity;
}
