package com.classfit.support;

import com.classfit.constant.RedisConstant;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScheduleStockService {
    private static final long RESERVATION_LEASE_MS = 600_000;

    private static final DefaultRedisScript<Long> DEDUCT = new DefaultRedisScript<>("""
            redis.replicate_commands()
            local stock = tonumber(redis.call('GET', KEYS[1]))
            if not stock then return -1 end
            if stock <= 0 then return 0 end
            local time = redis.call('TIME')
            local now = time[1] * 1000 + math.floor(time[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', now)
            redis.call('ZADD', KEYS[2], now + tonumber(ARGV[2]), ARGV[1])
            redis.call('PEXPIRE', KEYS[2], ARGV[2])
            redis.call('DECRBY', KEYS[1], 1)
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> FINISH = new DefaultRedisScript<>("""
            if redis.call('ZREM', KEYS[2], ARGV[1]) == 1 and ARGV[2] == '1'
                and tonumber(redis.call('GET', KEYS[1])) then
                redis.call('INCRBY', KEYS[1], 1)
            end
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('EXISTS', KEYS[1]) == 1 then
                return redis.call('INCRBY', KEYS[1], 1)
            end
            redis.call('SET', KEYS[1], ARGV[1])
            return tonumber(ARGV[1])
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE_GROUP = new DefaultRedisScript<>("""
            local stock = tonumber(redis.call('GET', KEYS[1]))
            local available = tonumber(ARGV[1])
            if stock then available = math.min(stock + tonumber(ARGV[2]), available) end
            redis.call('SET', KEYS[1], available)
            return available
            """, Long.class);
    private static final DefaultRedisScript<Long> RECONCILE = new DefaultRedisScript<>("""
            redis.replicate_commands()
            local time = redis.call('TIME')
            local now = time[1] * 1000 + math.floor(time[2] / 1000)
            redis.call('ZREMRANGEBYSCORE', KEYS[2], '-inf', now)
            if redis.call('ZCARD', KEYS[2]) > 0 then
                redis.call('DEL', KEYS[3])
                return -2
            end

            local current = redis.call('GET', KEYS[1])
            local present = ARGV[1] == '1'
            if (present and current ~= ARGV[2]) or (not present and current) then
                redis.call('DEL', KEYS[3])
                return -1
            end
            if current == ARGV[3] then
                redis.call('DEL', KEYS[3])
                return 0
            end

            local interval = tonumber(ARGV[5])
            local fingerprint = ARGV[1] .. ':' .. ARGV[2] .. ':' .. ARGV[3] .. ':' .. ARGV[4]
            local previous = redis.call('GET', KEYS[3])
            local separator = previous and string.find(previous, '|', 1, true)
            if separator and string.sub(previous, separator + 1) == fingerprint then
                local recorded = tonumber(string.sub(previous, 1, separator - 1))
                if now - recorded < interval then return 0 end
                redis.call('SET', KEYS[1], ARGV[3])
                redis.call('DEL', KEYS[3])
                return 1
            end
            redis.call('PSETEX', KEYS[3], interval * 2, tostring(now) .. '|' .. fingerprint)
            return 0
            """, Long.class);

    private final StringRedisTemplate stringRedisTemplate;

    /**
     * 在一次 Lua 执行中记录在途预约并预扣库存。事务提交前，对账不会覆盖该场次库存。
     */
    public boolean tryDeduct(Long scheduleId, int expected) {
        var keys = List.of(stockKey(scheduleId), leaseKey(scheduleId));
        String token = UUID.randomUUID().toString();
        String lease = Long.toString(RESERVATION_LEASE_MS);
        Long result = stringRedisTemplate.execute(DEDUCT, keys, token, lease);
        if (Long.valueOf(-1).equals(result)) {
            warm(scheduleId, expected);
            result = stringRedisTemplate.execute(DEDUCT, keys, token, lease);
        }
        if (!Long.valueOf(1).equals(result)) {
            return false;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                try {
                    stringRedisTemplate.execute(FINISH, keys, token, status == STATUS_COMMITTED ? "0" : "1");
                } catch (DataAccessException ex) {
                    log.warn("预约库存锁清理失败，等待库存对账 scheduleId={}", scheduleId, ex);
                }
            }
        });
        return true;
    }

    public void warm(Long scheduleId, int expected) {
        stringRedisTemplate.opsForValue().setIfAbsent(stockKey(scheduleId), Integer.toString(Math.max(expected, 0)));
    }

    public void release(Long scheduleId) {
        stringRedisTemplate.opsForValue().increment(stockKey(scheduleId));
    }

    public void release(Long scheduleId, int expectedIfAbsent) {
        stringRedisTemplate.execute(RELEASE, List.of(stockKey(scheduleId)), Integer.toString(Math.max(expectedIfAbsent, 0)));
    }

    public void releaseGroupSeats(long scheduleId, int available, int released) {
        try {
            stringRedisTemplate.execute(RELEASE_GROUP, List.of(stockKey(scheduleId)),
                    Integer.toString(available), Integer.toString(released));
        } catch (DataAccessException ex) {
            log.warn("拼团释放库存缓存失败，等待对账 scheduleId={}", scheduleId, ex);
        }
    }

    public Integer read(Long scheduleId) {
        String value = readRaw(scheduleId);
        if (value == null) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public String readRaw(Long scheduleId) {
        return stringRedisTemplate.opsForValue().get(stockKey(scheduleId));
    }

    public int reconcile(Long scheduleId, String observed, int expected, int scheduleVersion, long interval) {
        Long result = stringRedisTemplate.execute(RECONCILE,
                List.of(stockKey(scheduleId), leaseKey(scheduleId), "schedule:stock-observation:" + scheduleId),
                observed == null ? "0" : "1", observed == null ? "" : observed,
                Integer.toString(expected), Integer.toString(scheduleVersion), Long.toString(interval));
        return result == null ? 0 : result.intValue();
    }

    private String stockKey(Long scheduleId) {
        return RedisConstant.SCHEDULE_STOCK_KEY + scheduleId;
    }

    private String leaseKey(Long scheduleId) {
        return "schedule:stock-inflight:" + scheduleId;
    }
}
