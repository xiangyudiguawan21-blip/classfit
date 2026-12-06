package com.classfit.dto;

import jakarta.validation.constraints.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

public final class ReviewQueryDTO {
    private ReviewQueryDTO() {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class SubjectQuery extends PageQueryDTO {
        @Positive
        private Long courseId;
        @Positive
        private Long coachId;
        @Min(1) @Max(5)
        private Integer rating;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class PublicQuery extends SubjectQuery {
        private Boolean hasImage;
        @Pattern(regexp = "latest|rating")
        private String sortBy;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class MineQuery extends PageQueryDTO {
        @Min(0) @Max(2)
        private Integer status;
    }

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class AdminQuery extends SubjectQuery {
        @Min(0) @Max(2)
        private Integer status;
        @Size(max = 500)
        private String keyword;
    }
}
