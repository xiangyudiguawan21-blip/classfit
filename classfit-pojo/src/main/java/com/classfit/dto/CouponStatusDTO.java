package com.classfit.dto;

import jakarta.validation.constraints.*;

public record CouponStatusDTO(@NotNull @Positive Long id, @NotNull @Min(0) @Max(1) Integer status,
                              @NotNull @PositiveOrZero Integer version, @Size(max = 100) String reason) {}
