package com.classfit.vo;

import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

public final class PlanVO {
    private PlanVO() {}

    @Data
    public static class PlanListRow {
        private String id;
        private String name;
        private String goal;
        private int weeks;
        private int status;
        private int source;
        private int itemCount;
        private int bookedCount;
        private int doneCount;
        private LocalDateTime createTime;
    }

    public record CreatedPlan(String planId, String draftId, int status, int source, int itemCount,
                              LocalDateTime createTime) {}

    public record PlanItemDetail(String id, int dayIndex, String courseType, Integer courseTypeCode, int intensity,
                                 String note, int status, String scheduleId, String bookingId,
                                 LocalDateTime startTime, Integer bookingStatus) {}

    public record PlanDetail(String id, String name, String goal, int weeks, int status, int source,
                             LocalDateTime createTime, int finishedCount, List<PlanItemDetail> items) {}

    public record PlanExecutionItem(String itemId, int dayIndex, String result, String scheduleId,
                                    String bookingId, String waitlistId, String reason) {}

    public record ExecutedPlan(String planId, int planStatus, int totalCount, int successCount, int waitlistCount,
                               int skippedCount, int failedCount, List<PlanExecutionItem> items) {}

    public record AbandonedPlan(String planId, int status, int keptBookingCount, LocalDateTime abandonTime) {}
}
