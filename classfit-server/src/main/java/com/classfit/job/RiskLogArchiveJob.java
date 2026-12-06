package com.classfit.job;

import com.classfit.service.AdminRiskService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
@Slf4j
public class RiskLogArchiveJob {
    private static final int BATCH_SIZE = 500;

    private final AdminRiskService risks;
    private final Clock clock;

    @Scheduled(cron = "${classfit.job.risk-log-archive-cron:0 20 3 * * *}", zone = "Asia/Shanghai")
    public void archive() {
        LocalDateTime cutoff = LocalDateTime.now(clock).minusDays(180);
        long total = 0;
        int moved;
        do {
            moved = risks.archiveBatch(cutoff, BATCH_SIZE);
            total += moved;
        } while (moved == BATCH_SIZE);
        if (total > 0) {
            log.info("已归档 {} 条风控日志", total);
        }
    }
}
