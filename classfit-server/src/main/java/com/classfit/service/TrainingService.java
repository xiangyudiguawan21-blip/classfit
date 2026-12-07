package com.classfit.service;

import com.classfit.context.BaseContext;
import com.classfit.exception.BusinessException;
import com.classfit.mapper.TrainingQueries;
import com.classfit.vo.TrainingVO.Calendar;
import com.classfit.vo.TrainingVO.CalendarBooking;
import com.classfit.vo.TrainingVO.MonthComparison;
import com.classfit.vo.TrainingVO.Stats;
import com.classfit.vo.TrainingVO.TrainingDay;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TrainingService {
    private static final Pattern MONTH = Pattern.compile("[1-9][0-9]{3}-(0[1-9]|1[0-2])");
    private static final Map<Integer, String> COURSE_TYPES = Map.of(
            1, "瑜伽", 2, "搏击", 3, "舞蹈", 4, "力量", 5, "单车", 6, "普拉提", 7, "其他");

    private final TrainingQueries queries;
    private final Clock clock;

    public Calendar calendar(String input, Long venueId) {
        YearMonth current = YearMonth.now(clock);
        YearMonth month = parseMonth(input);
        if (month.isBefore(current.minusMonths(3)) || month.isAfter(current.plusMonths(3))) {
            throw new BusinessException(1003, "仅支持查询当前月及前后三个月");
        }
        var bookings = queries.bookings(BaseContext.getUserId(), month, venueId);
        var byDay = bookings.stream().collect(Collectors.groupingBy(item -> item.startTime().toLocalDate()));
        var days = new ArrayList<TrainingDay>(month.lengthOfMonth());
        for (int i = 1; i <= month.lengthOfMonth(); i++) {
            LocalDate date = month.atDay(i);
            List<CalendarBooking> items = byDay.getOrDefault(date, List.of());
            days.add(new TrainingDay(date, !items.isEmpty(), items.size(), items));
        }
        int done = (int) bookings.stream().filter(item -> item.status() == 3).count();
        return new Calendar(month.toString(), bookings.size(), done, days);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Stats stats(String input) {
        LocalDate today = LocalDate.now(clock);
        YearMonth month = input == null ? YearMonth.from(today) : parseMonth(input);
        long userId = BaseContext.getUserId();
        var totals = queries.totals(userId, month);
        var prior = queries.totals(userId, month.minusMonths(1));
        Integer favorite = queries.favoriteType(userId, month);
        return new Stats(month.toString(), totals.bookings(), totals.completed(), totals.minutes(), totals.calories(),
                queries.streak(userId, today), favorite, favorite == null ? null : COURSE_TYPES.get(favorite), totals.rating(),
                new MonthComparison(totals.completed() - prior.completed(), totals.minutes() - prior.minutes()));
    }

    private YearMonth parseMonth(String input) {
        if (input == null || !MONTH.matcher(input).matches()) {
            throw new BusinessException(1003, "月份格式应为 yyyy-MM");
        }
        return YearMonth.parse(input);
    }
}
