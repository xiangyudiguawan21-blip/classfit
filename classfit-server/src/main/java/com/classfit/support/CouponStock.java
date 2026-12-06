package com.classfit.support;

import com.classfit.constant.RedisConstant;
import com.classfit.entity.Coupon;
import com.classfit.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class CouponStock {
    public static final int UNLIMITED = -1;

    private static final DefaultRedisScript<Long> TAKE = new DefaultRedisScript<>("""
            local stock = tonumber(redis.call('GET', KEYS[1]))
            local available = tonumber(ARGV[1])
            if not stock or stock > available then stock = available end
            if stock <= 0 then return -1 end
            redis.call('SET', KEYS[1], stock - 1)
            return stock - 1
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE_LOCK = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;

    public void limitRequests(Long userId) {
        Long count = redis.execute(RATE, List.of("risk:coupon:receive:" + userId));
        if (count != null && count > 20) {
            throw new BusinessException(1202, "操作过于频繁，请稍后再试");
        }
    }

    public void lockClaim(Long userId, Long couponId) {
        String key = RedisConstant.COUPON_LOCK_KEY + userId + ":" + couponId;
        String owner = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, Duration.ofSeconds(5)))) {
            throw new BusinessException(1208, "系统繁忙，请重试");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                try {
                    redis.execute(RELEASE_LOCK, List.of(key), owner);
                } catch (DataAccessException ex) {
                    log.warn("领券锁释放失败，等待自动过期 couponId={}", couponId, ex);
                }
            }
        });
    }

    // 调用者必须持有券模板行锁。Redis 丢失时，以该锁下读取的 DB 数量重建。
    public int take(Coupon coupon) {
        int available = databaseRemaining(coupon);
        if (available == UNLIMITED) {
            return UNLIMITED;
        }
        Long remaining = redis.execute(TAKE, List.of(key(coupon.getId())), Integer.toString(available));
        if (remaining == null || remaining < 0) {
            throw new BusinessException(1401, "该券已领完");
        }
        invalidateOnRollback(coupon.getId());
        return remaining.intValue();
    }

    public int remaining(Coupon coupon) {
        int fallback = databaseRemaining(coupon);
        if (fallback == UNLIMITED || coupon.getStatus() == 0) {
            return fallback;
        }
        try {
            String value = redis.opsForValue().get(key(coupon.getId()));
            return value == null ? fallback : Math.min(fallback, Math.max(0, Integer.parseInt(value)));
        } catch (DataAccessException | NumberFormatException ex) {
            return fallback;
        }
    }

    public boolean initialize(Coupon coupon) {
        if (coupon.getStatus() == 0 || databaseRemaining(coupon) == UNLIMITED) {
            return false;
        }
        invalidateOnRollback(coupon.getId());
        try {
            redis.opsForValue().set(key(coupon.getId()), Integer.toString(databaseRemaining(coupon)));
            return true;
        } catch (DataAccessException ex) {
            log.warn("优惠券库存初始化失败，后续领取时重建 couponId={}", coupon.getId(), ex);
            return false;
        }
    }

    public int changeDistribution(Coupon coupon, boolean enabled) {
        int available = enabled ? databaseRemaining(coupon) : remaining(coupon);
        String key = key(coupon.getId());
        invalidateOnRollback(coupon.getId());
        if (enabled && available != UNLIMITED) {
            redis.opsForValue().set(key, Integer.toString(available));
        } else {
            redis.delete(key);
        }
        return enabled ? 0 : available;
    }

    private void invalidateOnRollback(Long couponId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status != STATUS_COMMITTED) {
                    try {
                        // 作废缓存，不直接加回，避免和停发、重新发放产生计数竞态。
                        redis.delete(key(couponId));
                    } catch (DataAccessException ex) {
                        log.warn("优惠券回滚后清理库存缓存失败 couponId={}", couponId, ex);
                    }
                }
            }
        });
    }

    private int databaseRemaining(Coupon coupon) {
        return coupon.getTotalNum() == 0 ? UNLIMITED : coupon.getTotalNum() - coupon.getIssuedNum();
    }

    private String key(Long id) {
        return RedisConstant.COUPON_STOCK_KEY + id;
    }
}
