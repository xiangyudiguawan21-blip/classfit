package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CardPurchaseDTO(
        @NotNull @Min(1) @Max(3) Integer type,
        Integer credits,
        @Size(max = 50) String name,
        @Min(value = 1, message = "支付渠道仅支持 1（模拟支付）")
        @Max(value = 1, message = "支付渠道仅支持 1（模拟支付）") Integer channel) {}
