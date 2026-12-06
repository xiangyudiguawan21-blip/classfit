package com.classfit.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CouponUseQueryDTO {
    @NotNull @Positive
    private Long scheduleId;
    @Positive
    private Long cardId;
    @DecimalMin("0.00") @Digits(integer = 8, fraction = 2)
    private BigDecimal amount;
}
