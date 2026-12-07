package com.classfit.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeVectors {
    private final StringRedisTemplate redis;

    void stage(Map<String, String> entries) {
        var result = redis.executePipelined((RedisCallback<Void>) connection -> {
            entries.forEach((key, value) -> connection.stringCommands()
                    .setEx(bytes(key), Duration.ofDays(1).toSeconds(), bytes(value)));
            return null;
        });
        assertWritten(result);
    }

    void confirmInTransaction(List<String> keys) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    discard(keys);
                }
            }
        });
        var result = redis.executePipelined((RedisCallback<Void>) connection -> {
            keys.forEach(key -> connection.keyCommands().persist(bytes(key)));
            return null;
        });
        assertWritten(result);
    }

    void removeAfterCommit(List<String> keys) {
        if (keys.isEmpty()) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                discard(keys);
            }
        });
    }

    void discard(List<String> keys) {
        try {
            redis.delete(keys.stream().filter(key -> key.startsWith("kb:vec:")).toList());
        } catch (RuntimeException ex) {
            log.warn("知识库旧向量清理失败，切片已不参与检索：{}", ex.getClass().getSimpleName());
        }
    }

    private static void assertWritten(List<Object> replies) {
        if (replies.stream().anyMatch(reply -> !Boolean.TRUE.equals(reply))) {
            throw new IllegalStateException("知识文档向量写入 Redis 失败");
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}
