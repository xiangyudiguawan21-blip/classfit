package com.classfit.service;

import com.classfit.exception.BusinessException;
import com.classfit.mapper.DashboardQueries;
import com.classfit.mapper.DashboardQueries.BookingDay;
import com.classfit.mapper.DashboardQueries.MoneyDay;
import com.classfit.mapper.DashboardQueries.TopOrder;
import com.classfit.mapper.DashboardQueries.UserDay;
import com.classfit.vo.AdminDashboardVO.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminDashboardService {
    private static final BigDecimal ZERO_MONEY = new BigDecimal("0.00");
    private static final Duration SUMMARY_TTL = Duration.ofSeconds(60);

    private final DashboardQueries queries;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;

    @Transactional(readOnly = true)
    public Summary summary(LocalDate requestedDate) {
        LocalDate date = requestedDate == null ? LocalDate.now(clock) : requestedDate;
        validateDate(date);
        String key = "dashboard:summary:" + date;
        Summary cached = readSummary(key);
        if (cached != null) {
            return cached;
        }

        LocalDate until = date.plusDays(1);
        BookingDay booking = queries.bookings(date, until, null).stream().findFirst()
                .orElse(new BookingDay(date, 0, 0, 0));
        BigDecimal money = queries.revenue(date, until, null).stream().findFirst().map(MoneyDay::revenue)
                .orElse(ZERO_MONEY);
        int users = queries.users(date, until, null).stream().findFirst().map(UserDay::count).orElse(0);
        var capacity = queries.capacity(date, until);
        var queues = queries.queues(LocalDateTime.now(clock));
        Summary summary = new Summary(date, booking.booked(), booking.checkedIn(), booking.noShow(),
                rate(capacity.bookedTotal(), capacity.capacityTotal()), rate(booking.checkedIn(), booking.booked()),
                rate(booking.noShow(), booking.booked()), money, users, queues.waiting(), queues.groups(),
                queues.reviews(), queues.refunds(), capacity.capacityTotal(), capacity.bookedTotal());

        try {
            redis.opsForValue().set(key, json.writeValueAsString(summary), SUMMARY_TTL);
        } catch (DataAccessException | JsonProcessingException ex) {
            log.debug("看板总览缓存写入失败 date={}", date, ex);
        }
        return summary;
    }

    @Transactional(readOnly = true)
    public Trend trend(int days, String metric, Long venueId) {
        validateDays(days);
        if (venueId != null && venueId <= 0) {
            throw new BusinessException(1003, "场馆 ID 不合法");
        }
        boolean all = "all".equals(metric);
        if (!all && !List.of("booking", "revenue", "user").contains(metric)) {
            throw new BusinessException(1003, "指标仅支持 booking、revenue、user 或 all");
        }

        LocalDate until = LocalDate.now(clock).plusDays(1);
        LocalDate from = until.minusDays(days);
        List<LocalDate> dates = from.datesUntil(until).toList();
        Map<String, List<? extends Number>> series = new LinkedHashMap<>();
        Map<LocalDate, BookingDay> bookings = Map.of();
        if (all || "booking".equals(metric)) {
            bookings = queries.bookings(from, until, venueId).stream()
                    .collect(Collectors.toMap(BookingDay::day, row -> row));
            var rows = bookings;
            series.put("bookingCount", dates.stream().map(date -> rows.containsKey(date) ? rows.get(date).booked() : 0).toList());
        }
        if (all || "revenue".equals(metric)) {
            var rows = queries.revenue(from, until, venueId).stream()
                    .collect(Collectors.toMap(MoneyDay::day, MoneyDay::revenue));
            series.put("revenue", dates.stream().map(date -> rows.getOrDefault(date, ZERO_MONEY)).toList());
        }
        if (all || "user".equals(metric)) {
            var rows = queries.users(from, until, venueId).stream()
                    .collect(Collectors.toMap(UserDay::day, UserDay::count));
            series.put("newUserCount", dates.stream().map(date -> rows.getOrDefault(date, 0)).toList());
        }
        if (all || "booking".equals(metric)) {
            var rows = bookings;
            series.put("checkedInCount", dates.stream().map(date -> rows.containsKey(date) ? rows.get(date).checkedIn() : 0).toList());
        }
        return new Trend(days, dates, series);
    }

    @Transactional(readOnly = true)
    public TopCourses topCourses(int days, int limit, String sortBy) {
        validateDays(days);
        if (limit < 1 || limit > 20) {
            throw new BusinessException(1003, "排行条数需在 1 到 20 之间");
        }
        TopOrder order = switch (sortBy) {
            case "booking" -> TopOrder.BOOKING;
            case "revenue" -> TopOrder.REVENUE;
            case "rating" -> TopOrder.RATING;
            default -> throw new BusinessException(1003, "排序仅支持 booking、revenue 或 rating");
        };
        LocalDate until = LocalDate.now(clock).plusDays(1);
        var rows = queries.top(until.minusDays(days), until, order, limit);
        return new TopCourses(days, IntStream.range(0, rows.size()).mapToObj(index -> {
            var row = rows.get(index);
            return new CourseRank(index + 1, row.id(), row.name(), row.type(), row.bookings(), row.checkedIn(),
                    row.revenue(), row.rating(), rate(row.bookings(), row.capacity()));
        }).toList());
    }

    private Summary readSummary(String key) {
        try {
            String value = redis.opsForValue().get(key);
            return value == null ? null : json.readValue(value, Summary.class);
        } catch (DataAccessException | JsonProcessingException ex) {
            log.debug("看板总览缓存读取失败 key={}", key, ex);
            return null;
        }
    }

    private BigDecimal rate(int count, int denominator) {
        if (denominator <= 0) {
            return ZERO_MONEY;
        }
        return BigDecimal.valueOf(Math.max(0, Math.min(count, denominator)))
                .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
    }

    private void validateDays(int days) {
        if (days < 1) {
            throw new BusinessException(1003, "查询天数至少为 1 天");
        }
        if (days > 90) {
            throw new BusinessException(1003, "查询天数不能超过 90 天");
        }
    }

    private void validateDate(LocalDate date) {
        if (date.getYear() < 1000 || date.getYear() > 9999 || date.equals(LocalDate.of(9999, 12, 31))) {
            throw new BusinessException(1003, "统计日期超出数据库支持范围");
        }
    }
}
