package com.classfit.support;

import com.classfit.vo.NotificationVO.Unread;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Duration;

@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationUnreadCache {
    private static final Duration TTL = Duration.ofSeconds(10);
    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public Unread get(Long userId) {
        try {
            String value = redis.opsForValue().get(key(userId));
            return value == null ? null : json.readValue(value, Unread.class);
        } catch (DataAccessException | JsonProcessingException ex) {
            log.debug("未读消息缓存读取失败 userId={}", userId, ex);
            return null;
        }
    }

    public void put(Long userId, Unread unread) {
        try {
            redis.opsForValue().set(key(userId), json.writeValueAsString(unread), TTL);
        } catch (DataAccessException | JsonProcessingException ex) {
            log.debug("未读消息缓存写入失败 userId={}", userId, ex);
        }
    }

    public void invalidateAfterCommit(Long userId) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    redis.delete(key(userId));
                } catch (DataAccessException ex) {
                    log.debug("未读消息缓存清理失败 userId={}", userId, ex);
                }
            }
        });
    }

    private String key(Long userId) {
        return "notification:unread:" + userId;
    }
}
