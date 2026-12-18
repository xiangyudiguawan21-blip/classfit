package com.classfit.job;

import com.classfit.entity.CourseSchedule;
import com.classfit.entity.OperationLog;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.OperationLogMapper;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.ResultSet;
import java.time.*;
import java.util.List;
import java.util.function.Consumer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BookingNoShowJobTest {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-18T00:00:00Z"), ZoneOffset.UTC);
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);
    private final CourseScheduleMapper schedules = mock(CourseScheduleMapper.class);
    private final OperationLogMapper logs = mock(OperationLogMapper.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final TransactionTemplate tx = mock(TransactionTemplate.class);
    private final BookingNoShowJob job = new BookingNoShowJob(schedules, logs, jdbc, tx, CLOCK);

    private void candidate(LocalDateTime start, int update) throws Exception {
        ResultSet row = mock(ResultSet.class);
        when(row.getLong(1)).thenReturn(11L);
        when(row.getLong(2)).thenReturn(22L);
        when(row.getLong(3)).thenReturn(33L);
        when(jdbc.query(contains("s.start_time < ?"), any(RowMapper.class), eq(NOW.minusHours(24).minusMinutes(30))))
                .thenAnswer(i -> List.of(i.<RowMapper<?>>getArgument(1).mapRow(row, 0)));
        doAnswer(i -> { i.<Consumer<Object>>getArgument(0).accept(null); return null; })
                .when(tx).executeWithoutResult(any());
        CourseSchedule schedule = new CourseSchedule();
        schedule.setStatus(1);
        schedule.setStartTime(start);
        when(schedules.selectByIdForUpdate(22L)).thenReturn(schedule);
        when(jdbc.update(contains("UPDATE booking SET status = 4"), eq(11L))).thenReturn(update);
    }

    @Test void closingBoundaryDoesNotMarkNoShow() throws Exception {
        candidate(NOW.minusHours(24).minusMinutes(30), 0);
        job.settleNoShows();
        verify(jdbc, never()).update(contains("UPDATE booking"), anyLong());
        verifyNoInteractions(logs);
    }

    @Test void thirdRecentNoShowFreezesSevenDaysAndDeductsCreditOnce() throws Exception {
        candidate(NOW.minusDays(2), 1);
        when(jdbc.queryForList(contains("SELECT credit_score"), eq(Integer.class), eq(33L))).thenReturn(List.of(8));
        when(jdbc.queryForObject(contains("SELECT COUNT(*)"), eq(Integer.class), eq(33L), eq(NOW.minusDays(30)), eq(NOW))).thenReturn(3);
        job.settleNoShows();
        verify(jdbc).update(contains("UPDATE user SET credit_score"), eq(0), eq(NOW.plusDays(7)), eq(NOW.plusDays(7)), eq(NOW.plusDays(7)), eq(33L));
        var log = org.mockito.ArgumentCaptor.forClass(OperationLog.class);
        verify(logs).insert(log.capture());
        assertEquals("BOOKING_NO_SHOW", log.getValue().getAction());
        assertEquals(11L, log.getValue().getTargetId());
        when(jdbc.update(contains("UPDATE booking SET status = 4"), eq(11L))).thenReturn(0);
        job.settleNoShows();
        verifyNoMoreInteractions(logs);
    }

    @Test void belowThresholdDeductsWithoutFreeze() throws Exception {
        candidate(NOW.minusDays(2), 1);
        when(jdbc.queryForList(contains("SELECT credit_score"), eq(Integer.class), eq(33L))).thenReturn(List.of(100));
        when(jdbc.queryForObject(contains("SELECT COUNT(*)"), eq(Integer.class), eq(33L), eq(NOW.minusDays(30)), eq(NOW))).thenReturn(2);
        job.settleNoShows();
        verify(jdbc).update(contains("UPDATE user SET credit_score"), eq(90), isNull(), isNull(), isNull(), eq(33L));
    }
}
