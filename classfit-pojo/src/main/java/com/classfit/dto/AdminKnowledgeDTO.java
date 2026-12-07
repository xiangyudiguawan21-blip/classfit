package com.classfit.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;

public final class AdminKnowledgeDTO {
    private AdminKnowledgeDTO() {}

    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class Query extends PageQueryDTO {
        @Size(max = 200)
        private String keyword;
        @Size(max = 50)
        private String category;
        @Min(0) @Max(1)
        private Integer publishStatus;
        @Min(0) @Max(3)
        private Integer indexStatus;
    }

    public record KnowledgeCreateRequest(
            @NotBlank @Size(max = 200) String title,
            @Size(max = 50) String category,
            @NotBlank @Size(max = 50000) String content,
            @Size(max = 500) String summary,
            @Size(max = 255) String source,
            @Size(max = 10) List<@NotBlank @Size(max = 255) String> tags,
            @Min(0) @Max(1) Integer publishStatus) {}

    public record KnowledgeEditRequest(
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,18}", message = "知识文档 ID 格式不正确") String id,
            @Size(max = 200) String title,
            @Size(max = 50) String category,
            @Size(max = 50000) String content,
            @Size(max = 500) String summary,
            @Size(max = 255) String source,
            @Size(max = 10) List<@NotBlank @Size(max = 255) String> tags) {}

    public record KnowledgePublishRequest(
            @NotNull @Pattern(regexp = "[1-9][0-9]{0,18}", message = "知识文档 ID 格式不正确") String id,
            @NotNull @Min(0) @Max(1) Integer publishStatus,
            @Size(max = 500) String reason) {}
}
