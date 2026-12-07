package com.classfit.vo;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public final class TrainingVO {
    private TrainingVO() {}

    public record Calendar(String month, int totalCount, int doneCount, List<TrainingDay> days) {}

    public record TrainingDay(LocalDate date, boolean hasTraining, int bookingCount, List<CalendarBooking> items) {}

    public record CalendarBooking(String bookingId, String courseName, Integer courseType, LocalDateTime startTime,
                                  int status, String coachName, String venueName) {}

    public record Stats(String month, int totalCount, int doneCount, int totalMinutes, int totalCalories,
                        int streakDays, Integer favoriteType, String favoriteTypeName, BigDecimal avgRating,
                        MonthComparison compareLastMonth) {}

    public record MonthComparison(int countDiff, int minutesDiff) {}
}
