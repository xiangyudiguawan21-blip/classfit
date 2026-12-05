package com.classfit.support;

import com.classfit.constant.RedisConstant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 场次 Redis 库存预扣（铁律：Redis 只做快速过滤，MySQL L1 容量校验才是最终依据）
 */
@Component
@RequiredArgsConstructor
public class ScheduleStockService {

    private static final DefaultRedisScript<Long> DEDUCT_SCRIPT = new DefaultRedisScript<>(
            "local v = redis.call('GET', KEYS[1]) " +
                    "if not v then return -1 end " +
                    "if tonumber(v) <= 0 then return 0 end " +
                    "redis.call('DECRBY', KEYS[1], 1) " +
                    "return 1",
            Long.class);

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * @param scheduleId 场次 ID
     * @param expected   缓存未命中时的期望库存（capacity - booked - activeHold - groupLocked）
     * @return 是否成功预扣
     */
    public boolean tryDeduct(Long scheduleId, int expected) {
        String key = RedisConstant.SCHEDULE_STOCK_KEY + scheduleId;
        Long result = execute(key);
        if (result != null && result == -1L) {
            stringRedisTemplate.opsForValue().setIfAbsent(key, String.valueOf(Math.max(expected, 0)));
            result = execute(key);
        }
        return result != null && result == 1L;
    }

    public void release(Long scheduleId) {
        stringRedisTemplate.opsForValue().increment(RedisConstant.SCHEDULE_STOCK_KEY + scheduleId);
    }

    /**
     * 回补库存：键存在则 INCR，键缺失（过期/被清理）则按期望值重建，避免凭空造出 1 个库存。
     */
    public void release(Long scheduleId, int expectedIfAbsent) {
        String key = RedisConstant.SCHEDULE_STOCK_KEY + scheduleId;
        if (Boolean.TRUE.equals(stringRedisTemplate.hasKey(key))) {
            stringRedisTemplate.opsForValue().increment(key);
        } else {
            stringRedisTemplate.opsForValue().set(key, String.valueOf(Math.max(expectedIfAbsent, 0)));
        }
    }

    public Integer read(Long scheduleId) {
        String value = stringRedisTemplate.opsForValue().get(RedisConstant.SCHEDULE_STOCK_KEY + scheduleId);
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long execute(String key) {
        return stringRedisTemplate.execute(DEDUCT_SCRIPT, List.of(key));
    }
}
