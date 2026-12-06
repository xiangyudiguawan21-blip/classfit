package com.classfit.dto;

import jakarta.validation.constraints.*;
import java.util.List;

public record ReviewSubmitDTO(
        @NotNull @Positive Long bookingId,
        @NotNull @Min(value = 1, message = "评分需在 1~5 之间") @Max(value = 5, message = "评分需在 1~5 之间")
        Integer rating,
        @Size(max = 500) String content,
        @Size(max = 5) List<@NotBlank @Size(max = 10) String> tags,
        Boolean anonymous) {}
