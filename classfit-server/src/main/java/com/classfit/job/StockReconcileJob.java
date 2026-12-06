package com.classfit.job;

import com.classfit.entity.CourseSchedule;
import com.classfit.entity.OperationLog;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.ScheduleStockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class StockReconcileJob {
    private static final int PAGE_SIZE = 200;
    private final JdbcTemplate jdbc;
    private final CourseScheduleMapper schedules;
    private final ScheduleCapacity capacity;
    private final ScheduleStockService stock;
    private final OperationLogMapper logs;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Value("${classfit.job.stock-reconcile-delay:300000}")
    private long interval;

    @Scheduled(fixedDelayString = "${classfit.job.stock-reconcile-delay:300000}")
    public void reconcile() {
        LocalDateTime now = LocalDateTime.now(clock);
        long cursor = 0;
        List<Long> ids;
        do {
            ids = jdbc.queryForList("""
                    SELECT id FROM course_schedule
                    WHERE id > ? AND deleted = 0 AND status IN (1,2) AND sale_time <= ? AND start_time > ?
                    ORDER BY id LIMIT ?
                    """, Long.class, cursor, now, now, PAGE_SIZE);
            for (Long id : ids) {
                try {
                    transactions.executeWithoutResult(status -> reconcileOne(id));
                } catch (RuntimeException ex) {
                    log.warn("场次库存对账失败 scheduleId={}", id, ex);
                }
                cursor = id;
            }
        } while (ids.size() == PAGE_SIZE);
    }

    private void reconcileOne(Long id) {
        CourseSchedule schedule = schedules.selectByIdForUpdate(id);
        LocalDateTime now = LocalDateTime.now(clock);
        if (schedule == null || (schedule.getStatus() != 1 && schedule.getStatus() != 2)
                || schedule.getSaleTime().isAfter(now) || !schedule.getStartTime().isAfter(now)) {
            return;
        }
        int expected = capacity.available(schedule, now);
        String observed = stock.readRaw(id);
        int outcome = stock.reconcile(id, observed, expected, schedule.getVersion(), interval);
        if (outcome == 1) {
            logs.insert(OperationLog.builder().operatorId(0L).operatorRole(0).operatorName("system")
                    .action("STOCK_RECONCILE").targetType("schedule").targetId(id)
                    .detail("Redis 库存 %s → %d".formatted(observed == null ? "缺失" : observed, expected))
                    .createTime(now).build());
        } else if (outcome < 0) {
            log.debug("跳过库存校准，记录变化或存在在途预约 scheduleId={} outcome={}", id, outcome);
        }
    }
}
