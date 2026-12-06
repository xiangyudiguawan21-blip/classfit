package com.classfit.dto;

import jakarta.validation.constraints.*;

public record ReviewStatusDTO(@NotNull @Positive Long id, @NotNull Integer status,
                              @Size(max = 200) String reason) {}
