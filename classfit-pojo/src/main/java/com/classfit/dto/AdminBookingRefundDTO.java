package com.classfit.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AdminBookingRefundDTO {
    @DecimalMin("0.00")
    @Digits(integer = 8, fraction = 2)
    private BigDecimal amount;

    @NotBlank(message = "请填写退款原因")
    @Size(max = 200, message = "退款原因不能超过200字符")
    private String reason;

    private Boolean refundCredits;
    private Boolean refundCoupon;
}
