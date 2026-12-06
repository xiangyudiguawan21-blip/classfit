package com.classfit.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CouponCreateDTO(
        @NotBlank @Size(max = 50) String name,
        @NotNull @Min(1) @Max(3) Integer type,
        @DecimalMin("0.00") @Digits(integer = 8, fraction = 2) BigDecimal thresholdAmount,
        @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal discountAmount,
        @DecimalMin("0.01") @DecimalMax("0.99") @Digits(integer = 1, fraction = 2) BigDecimal discountRatio,
        @NotNull @Min(1) @Max(100000) Integer totalNum,
        @Min(1) @Max(10) Integer perUserLimit,
        @NotNull @Min(1) @Max(365) Integer validDays,
        LocalDateTime receiveEndTime,
        @Min(0) @Max(1) Integer status) {}
