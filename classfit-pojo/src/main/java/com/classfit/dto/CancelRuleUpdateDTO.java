package com.classfit.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.List;

public record CancelRuleUpdateDTO(
        @NotNull @Size(min = 1, max = 10, message = "取消规则数量须在 1 到 10 条之间")
        List<@NotNull @Valid Rule> rules) {

    public record Rule(
            @Positive Long id,
            @NotBlank @Size(max = 50) String name,
            @NotNull @Min(0) @Max(168) Integer hoursBefore,
            @NotNull @DecimalMin(value = "0", message = "扣费比例需在 0~1 之间")
            @DecimalMax(value = "1", message = "扣费比例需在 0~1 之间")
            @Digits(integer = 1, fraction = 2) BigDecimal feeRatio,
            @NotNull Boolean deductCredits,
            @NotNull @Min(1) @Max(10) Integer sort,
            @NotNull Boolean enabled) {
    }
}
