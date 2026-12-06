package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

public record NotificationReadDTO(@Size(max = 100) List<@NotNull @Positive Long> ids,
                                  Boolean all, @Min(1) @Max(6) Integer type) {}
