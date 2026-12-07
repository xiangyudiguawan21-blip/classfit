package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

public final class AdminKnowledgeVO {
    private AdminKnowledgeVO() {}

    @Data
    public static class KnowledgeRow {
        private String id;
        private String title;
        private String source;
        private String category;
        private String summary;
        private int chunkCount;
        private int publishStatus;
        private int indexStatus;
        private String indexFailReason;
        private LocalDateTime createTime;
        private LocalDateTime publishTime;
    }

    public record KnowledgeCreated(String id, int publishStatus, int indexStatus, int chunkCount, String embeddingTaskId) {}
    public record KnowledgeEdited(String id, int publishStatus, int indexStatus, int chunkCount, boolean reindexed) {}
    public record KnowledgePublished(String id, int publishStatus, int indexStatus, LocalDateTime publishTime, boolean searchable) {}
    public record KnowledgeRetry(String id, int publishStatus, int indexStatus, String indexFailReason, String embeddingTaskId) {}
    public record KnowledgeImportTask(String docId, int indexStatus) {}
    public record KnowledgeImportFailure(String source, int code, String message) {}
    public record KnowledgeImported(String batchId, int total, int accepted, int rejected,
                                   List<KnowledgeImportTask> tasks, List<KnowledgeImportFailure> failures) {}
}
