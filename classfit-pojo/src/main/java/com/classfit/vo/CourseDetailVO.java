package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 小程序课程详情（3.2.4）
 */
@Data
public class CourseDetailVO {
    private String id;
    private String name;
    private Integer type;
    private Integer difficulty;
    private Integer durationMinutes;
    private String coachId;
    private String coachName;
    private String coverUrl;
    private String description;
    private BigDecimal avgRating;
    private Integer reviewCount;
    private Integer status;
    private Integer calories;
    private List<ReviewBrief> recentReviews;
    private List<NextSchedule> nextSchedules;

    @Data
    public static class ReviewBrief {
        private String id;
        private String nickname;
        private Integer rating;
        private String content;
        private LocalDateTime createTime;
    }

    @Data
    public static class NextSchedule {
        private String id;
        private LocalDateTime startTime;
        private String venueName;
        private String coachName;
        private Integer remain;
        private BigDecimal price;
        private LocalDateTime saleTime;
        private Integer status;
    }
}
