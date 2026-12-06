package com.classfit.support;

import com.classfit.constant.RedisConstant;
import com.classfit.entity.CourseSchedule;
import com.classfit.entity.Waitlist;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.mapper.WaitlistMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Set;

/**
 * 候补递补触发（3.6 / 5.6）：
 * 名额释放时在 L1 锁内取队首置 status=1 并设置 expire_at=MIN(now+10min, start_time)，锁位即出队。
 * 已到开课时间不再新发递补；返回 true 表示已递补，false 表示无有效候补（调用方回补可售库存）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class WaitlistPromotionService {

    private final CourseScheduleMapper scheduleMapper;
    private final WaitlistMapper waitlistMapper;
    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate stringRedisTemplate;
    private final Clock clock;
    private final NotificationOutbox notificationEvents;

    @Transactional(rollbackFor = Exception.class)
    public boolean tryPromote(Long scheduleId) {
        CourseSchedule schedule = scheduleMapper.selectByIdForUpdate(scheduleId);
        if (schedule == null) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (!schedule.getStartTime().isAfter(now)) {
            return false; // 已到开课时间，不再新发递补锁位
        }
        String queueKey = RedisConstant.WAITLIST_QUEUE_KEY + scheduleId;
        for (int attempt = 0; attempt < 5; attempt++) {
            Set<String> head = stringRedisTemplate.opsForZSet().range(queueKey, 0, 0);
            if (head == null || head.isEmpty()) {
                return false;
            }
            String member = head.iterator().next();
            Long waitlistId;
            try {
                waitlistId = Long.valueOf(member);
            } catch (NumberFormatException e) {
                stringRedisTemplate.opsForZSet().remove(queueKey, member);
                continue;
            }
            Waitlist waitlist = waitlistMapper.selectById(waitlistId);
            if (waitlist == null || !Integer.valueOf(0).equals(waitlist.getStatus())
                    || !scheduleId.equals(waitlist.getScheduleId())) {
                stringRedisTemplate.opsForZSet().remove(queueKey, member); // 脏数据清理
                continue;
            }
            LocalDateTime expireAt = now.plusMinutes(10);
            if (schedule.getStartTime().isBefore(expireAt)) {
                expireAt = schedule.getStartTime();
            }
            int updated = jdbcTemplate.update(
                    "UPDATE waitlist SET status = 1, notified_at = ?, expire_at = ? WHERE id = ? AND status = 0",
                    now, expireAt, waitlistId);
            if (updated == 0) {
                continue;
            }
            notificationEvents.waitlistPromoted(waitlist.getUserId(), waitlistId, expireAt);
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    try {
                        stringRedisTemplate.opsForZSet().remove(queueKey, member);
                    } catch (DataAccessException ex) {
                        log.warn("候补已锁位，缓存队列清理失败 waitlistId={}", waitlistId, ex);
                    }
                }
            });
            return true;
        }
        return false;
    }
}
