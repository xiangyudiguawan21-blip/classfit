package com.classfit.config;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.classfit.constant.RedisConstant;
import com.classfit.entity.CourseSchedule;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.support.ScheduleCapacity;
import com.classfit.support.ScheduleStockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 启动自举器（指南铁律4）
 * 1. 将种子账号占位密码 BCRYPT_INIT_* 一次性 BCrypt 加密回写（幂等，开箱即登）；
 * 2. 按 capacity - booked_count 预热未来场次 Redis 库存 schedule:stock:{id}（SET NX，不覆盖运行中状态）；
 * 3. 预热限量券 Redis 库存 coupon:stock:{id}（total_num - issued_num）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DataInitializer implements ApplicationRunner {

    private static final String DEFAULT_SEED_PASSWORD = "ClassFit@123";

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final BCryptPasswordEncoder passwordEncoder;
    private final CourseScheduleMapper schedules;
    private final ScheduleCapacity capacity;
    private final ScheduleStockService stock;
    private final Clock clock;

    @Override
    public void run(ApplicationArguments args) {
        // 自举失败不阻断启动（数据库/Redis 暂不可用时由后续业务请求兜底）
        runQuietly("种子密码加密回写", this::initSeedPassword);
        runQuietly("场次库存预热", this::initScheduleStock);
        runQuietly("券库存预热", this::initCouponStock);
    }

    private void runQuietly(String task, Runnable action) {
        try {
            action.run();
        } catch (Exception e) {
            log.warn("DataInitializer: {} 执行失败，已跳过：{}", task, e.getMessage());
        }
    }

    /** 种子账号占位密码 -> BCrypt 密文（只处理占位符，已加密的不动，天然幂等） */
    private void initSeedPassword() {
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM user WHERE deleted = 0 AND password LIKE 'BCRYPT_INIT_%'", Long.class);
        if (ids.isEmpty()) {
            return;
        }
        String encoded = passwordEncoder.encode(DEFAULT_SEED_PASSWORD);
        int updated = 0;
        for (Long id : ids) {
            updated += jdbcTemplate.update("UPDATE user SET password = ? WHERE id = ?", encoded, id);
        }
        log.info("DataInitializer: 已加密回写 {} 个种子账号初始密码", updated);
    }

    /** 启动时按统一容量口径回源，保留已有库存值。 */
    private void initScheduleStock() {
        LocalDateTime now = LocalDateTime.now(clock);
        var rows = schedules.selectList(Wrappers.<CourseSchedule>lambdaQuery()
                .in(CourseSchedule::getStatus, 1, 2).gt(CourseSchedule::getEndTime, now));
        for (CourseSchedule schedule : rows) {
            stock.warm(schedule.getId(), capacity.available(schedule, now));
        }
    }

    /** 限量券库存预热：expected = total_num - issued_num（SET NX 防覆盖） */
    private void initCouponStock() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT id, total_num, issued_num FROM coupon " +
                        "WHERE deleted = 0 AND status = 1 AND total_num > 0");
        for (Map<String, Object> row : rows) {
            long id = ((Number) row.get("id")).longValue();
            int total = ((Number) row.get("total_num")).intValue();
            int issued = ((Number) row.get("issued_num")).intValue();
            int expected = Math.max(total - issued, 0);
            String key = RedisConstant.COUPON_STOCK_KEY + id;
            Boolean created = stringRedisTemplate.opsForValue().setIfAbsent(key, String.valueOf(expected));
            if (Boolean.TRUE.equals(created)) {
                log.info("DataInitializer: 预热券库存 {} = {}", key, expected);
            }
        }
    }
}
