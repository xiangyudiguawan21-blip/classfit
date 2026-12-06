package com.classfit.dto;

import jakarta.validation.constraints.*;

public final class CoachCourseDTO {
    private CoachCourseDTO() {}

    public record Create(
            @NotBlank @Size(max = 100) String name,
            @NotNull @Min(1) @Max(7) Integer type,
            @Min(1) @Max(3) Integer difficulty,
            @NotNull @Min(15) @Max(180) Integer durationMinutes,
            @Min(0) @Max(2000) Integer calories,
            @Size(max = 255) String coverUrl,
            @Size(max = 2000) String description) {}

    public record Edit(
            @NotBlank @Pattern(regexp = "[1-9][0-9]{0,18}", message = "课程 ID 必须为正整数") String id,
            @NotNull @PositiveOrZero Integer version,
            @Size(max = 100) String name,
            @Min(1) @Max(7) Integer type,
            @Min(1) @Max(3) Integer difficulty,
            @Min(15) @Max(180) Integer durationMinutes,
            @Min(0) @Max(2000) Integer calories,
            @Size(max = 255) String coverUrl,
            @Size(max = 2000) String description) {}

    public record Version(@NotNull @PositiveOrZero Integer version) {}
}
