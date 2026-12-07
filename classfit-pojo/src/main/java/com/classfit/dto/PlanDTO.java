package com.classfit.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;
import java.util.List;

public final class PlanDTO {
    private PlanDTO() {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Query extends PageQueryDTO {
        @Min(0) @Max(3)
        private Integer status;
    }

    public record Create(@Pattern(regexp = "[A-Za-z0-9_-]{1,64}") String draftId,
                         @Size(max = 100) String name, @Size(max = 20) String goal,
                         @Min(1) @Max(12) Integer weeks, @Size(max = 28) List<@NotNull @Valid Item> items) {}

    public record Item(@NotNull @Min(1) @Max(7) Integer dayIndex,
                       @NotBlank @Size(max = 20) String courseType,
                       @Min(1) @Max(3) Integer intensity, @Size(max = 255) String note) {}

    public record Execute(LocalDate startDate, @Pattern(regexp = "[1-9][0-9]{0,18}") String cardId,
                          Boolean autoWaitlist) {}
}
