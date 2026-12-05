package com.classfit.job;

import com.classfit.entity.CourseSchedule;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.support.ScheduleStockService;
import com.classfit.support.WaitlistPromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 候补锁位超时巡检（3.6 / 5.6）：每 15 秒扫描 status=1 且 expire_at<now 的未转正候补，
 * 置 3 已过期（不扣信用分），并顺延下一位；无有效候补时按容量口径回补可售库存。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WaitlistExpireJob {

    private final JdbcTemplate jdbcTemplate;
    private final CourseScheduleMapper scheduleMapper;
    private final ScheduleStockService scheduleStockService;
    private final WaitlistPromotionService waitlistPromotionService;

    @Scheduled(fixedDelayString = "${classfit.job.waitlist-expire-delay:15000}")
    public void expireHolding() {
        List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM waitlist WHERE deleted = 0 AND status = 1 " +
                        "AND converted_booking_id IS NULL AND expire_at < NOW() LIMIT 100",
                Long.class);
        int expired = 0;
        for (Long id : ids) {
            try {
                Long scheduleId = jdbcTemplate.queryForObject(
                        "SELECT schedule_id FROM waitlist WHERE id = ?", Long.class, id);
                int updated = jdbcTemplate.update(
                        "UPDATE waitlist SET status = 3 WHERE id = ? AND status = 1 " +
                                "AND converted_booking_id IS NULL AND expire_at < NOW()", id);
                if (updated == 0) {
                    continue;
                }
                jdbcTemplate.update(
                        "UPDATE course_schedule SET waitlist_count = GREATEST(waitlist_count - 1, 0) WHERE id = ?",
                        scheduleId);
                if (!waitlistPromotionService.tryPromote(scheduleId)) {
                    releaseStock(scheduleId);
                }
                expired++;
            } catch (Exception e) {
                log.error("候补锁位超时处理失败 id={}", id, e);
            }
        }
        if (expired > 0) {
            log.info("WaitlistExpireJob: 本轮过期候补锁位 {} 笔", expired);
        }
    }

    private void releaseStock(Long scheduleId) {
        CourseSchedule schedule = scheduleMapper.selectById(scheduleId);
        if (schedule == null) {
            return;
        }
        Integer booked = jdbcTemplate.queryForObject(
                "SELECT booked_count FROM course_schedule WHERE id = ?", Integer.class, scheduleId);
        int expected = Math.max(schedule.getCapacity() - (booked == null ? 0 : booked), 0);
        scheduleStockService.release(scheduleId, expected);
    }
}
