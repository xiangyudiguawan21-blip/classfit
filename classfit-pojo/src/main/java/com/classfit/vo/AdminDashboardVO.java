package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class AdminDashboardVO {
    private AdminDashboardVO() {}

    public record Summary(LocalDate date, int bookingCount, int checkedInCount, int noShowCount,
                          BigDecimal occupancyRate, BigDecimal checkinRate, BigDecimal noShowRate, BigDecimal revenue,
                          int newUserCount, int activeWaitlistCount, int activeGroupBuyCount, int pendingReviewCount,
                          int pendingRefundCount, int capacityTotal, int bookedTotal) {}

    public record Trend(int days, List<LocalDate> dates, Map<String, List<? extends Number>> series) {}

    public record TopCourses(int days, List<CourseRank> list) {}

    public record CourseRank(int rank, Long courseId, String courseName, int type, int bookingCount,
                             int checkedInCount, BigDecimal revenue, BigDecimal avgRating, BigDecimal occupancyRate) {}
}
