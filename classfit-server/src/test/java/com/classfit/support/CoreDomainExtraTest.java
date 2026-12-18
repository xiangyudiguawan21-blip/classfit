package com.classfit.support;

import com.classfit.config.JacksonConfig;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.OperationLog;
import com.classfit.job.StockReconcileJob;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.result.PageResult;
import com.classfit.vo.BookingDetailVO;
import com.classfit.vo.ScheduleUpdateVO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * UT-BE-012 & UT-BE-014：
 * - JacksonConfig 全局 19 位 Long 转 String、PageResult 数值保留、ScheduleUpdateVO NON_NULL
 * - StockReconcileJob 双周期对账与 STOCK_RECONCILE 审计日志写入
 */
@ExtendWith(MockitoExtension.class)
class CoreDomainExtraTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-16T02:00:00Z"), ZONE);
    private static final LocalDateTime NOW = LocalDateTime.now(CLOCK);

    @Mock private JdbcTemplate jdbcTemplate;
    @Mock private CourseScheduleMapper scheduleMapper;
    @Mock private ScheduleCapacity capacity;
    @Mock private ScheduleStockService stockService;
    @Mock private OperationLogMapper logMapper;
    @Mock private TransactionTemplate transactionTemplate;

    @Test
    void jacksonConfigSerializesSnowflakeLongAsStringKeepsPageNumbersAndOmitsNullRescheduleFields() throws Exception {
        JacksonConfig config = new JacksonConfig();
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        config.jacksonCustomizer().customize(builder);
        ObjectMapper mapper = builder.build();

        // 19-digit Snowflake Long -> JSON String (zero precision loss)
        Map<String, Object> payload = Map.of("scheduleId", 2132460153504858114L, "count", 12);
        JsonNode node = mapper.readTree(mapper.writeValueAsString(payload));
        assertTrue(node.get("scheduleId").isTextual());
        assertEquals("2132460153504858114", node.get("scheduleId").asText());
        assertTrue(node.get("count").isNumber());

        // PageResult total & pages stay numeric
        PageResult<BookingDetailVO> page = new PageResult<>(12, 2, List.of());
        JsonNode pageNode = mapper.readTree(mapper.writeValueAsString(page));
        assertTrue(pageNode.get("total").isNumber());
        assertEquals(12, pageNode.get("total").asInt());
        assertTrue(pageNode.get("pages").isNumber());
        assertEquals(2, pageNode.get("pages").asInt());

        // ScheduleUpdateVO(rescheduled=false) omits null oldStartTime / newStartTime
        ScheduleUpdateVO upd = new ScheduleUpdateVO();
        upd.setId("2132460153504858114");
        upd.setRescheduled(false);
        upd.setAffectedPendingBookings(0);
        upd.setTightenedBookings(0);
        JsonNode updNode = mapper.readTree(mapper.writeValueAsString(upd));
        assertEquals("2132460153504858114", updNode.get("id").asText());
        assertFalse(updNode.has("oldStartTime"));
        assertFalse(updNode.has("newStartTime"));
    }

    @Test
    void stockReconcileJobRecordsAuditLogOnlyWhenSecondCycleCasSucceeds() {
        StockReconcileJob job = new StockReconcileJob(
                jdbcTemplate, scheduleMapper, capacity, stockService, logMapper, transactionTemplate, CLOCK
        );
        ReflectionTestUtils.setField(job, "interval", 300000L);

        CourseSchedule s = new CourseSchedule();
        s.setId(5001L);
        s.setStatus(1);
        s.setVersion(3);
        s.setSaleTime(NOW.minusHours(2));
        s.setStartTime(NOW.plusHours(4));

        when(jdbcTemplate.queryForList(contains("FROM course_schedule"), eq(Long.class), eq(0L), eq(NOW), eq(NOW), eq(200)))
                .thenReturn(List.of(5001L));
        doAnswer(inv -> {
            inv.<java.util.function.Consumer<Object>>getArgument(0).accept(null);
            return null;
        }).when(transactionTemplate).executeWithoutResult(any());
        when(scheduleMapper.selectByIdForUpdate(5001L)).thenReturn(s);
        when(capacity.available(s, NOW)).thenReturn(14);
        when(stockService.readRaw(5001L)).thenReturn("13");

        // Cycle 1: drift observed for first time -> outcome=-1, no audit log yet
        when(stockService.reconcile(5001L, "13", 14, 3, 300000L)).thenReturn(-1);
        job.reconcile();
        verify(logMapper, never()).insert(any());

        // Cycle 2: consistent drift without active booking lock -> outcome=1, writes STOCK_RECONCILE log
        when(stockService.reconcile(5001L, "13", 14, 3, 300000L)).thenReturn(1);
        job.reconcile();
        ArgumentCaptor<OperationLog> logCap = ArgumentCaptor.forClass(OperationLog.class);
        verify(logMapper, times(1)).insert(logCap.capture());
        assertEquals("STOCK_RECONCILE", logCap.getValue().getAction());
        assertEquals(5001L, logCap.getValue().getTargetId());
        assertTrue(logCap.getValue().getDetail().contains("13 → 14"));
    }
}
