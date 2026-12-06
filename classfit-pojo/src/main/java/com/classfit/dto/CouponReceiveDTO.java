package com.classfit.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record CouponReceiveDTO(@NotNull @Positive Long couponId) {}
