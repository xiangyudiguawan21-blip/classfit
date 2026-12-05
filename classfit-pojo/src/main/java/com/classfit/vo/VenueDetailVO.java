package com.classfit.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 小程序场馆详情（3.2.2）
 */
@Data
public class VenueDetailVO {
    private String id;
    private String name;
    private String city;
    private String district;
    private String address;
    private BigDecimal longitude;
    private BigDecimal latitude;
    private String phone;
    private String businessHours;
    private Integer status;
    private BigDecimal distanceKm;
    private String coverUrl;
    private String description;
    private List<CourseBrief> courses;
    private List<CoachBrief> coaches;

    @Data
    public static class CourseBrief {
        private String id;
        private String name;
        private Integer type;
        private Integer durationMinutes;
        private BigDecimal avgRating;
    }

    @Data
    public static class CoachBrief {
        private String id;
        private String realName;
        private String specialties;
        private BigDecimal rating;
    }
}
