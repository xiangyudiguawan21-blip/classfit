package com.classfit.support;

import com.classfit.dto.PlanDTO.Item;
import com.classfit.exception.BusinessException;
import com.classfit.vo.PlanVO.CreatedPlan;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

@Component
@RequiredArgsConstructor
@Slf4j
public class PlanDrafts {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;

    public record Draft(Long userId, String name, String goal, Integer weeks, List<Item> items,
                        String sessionId, LocalDateTime expireAt) {}

    public Draft require(long userId, String draftId) {
        var value = redis.opsForValue().get(draftKey(userId, draftId));
        if (value == null) {
            String owner = redis.opsForValue().get("ai:draft:owner:" + draftId);
            if (owner != null && !owner.equals(Long.toString(userId))) {
                throw new BusinessException(1002, "无权确认该训练计划草稿");
            }
            throw new BusinessException(1003, "训练计划草稿已过期，请重新生成");
        }
        try {
            Draft draft = json.readValue(value, Draft.class);
            if (draft == null || draft.expireAt != null && !draft.expireAt.isAfter(LocalDateTime.now(clock))) {
                throw new BusinessException(1003, "训练计划草稿已过期，请重新生成");
            }
            if (draft.userId != null && draft.userId != userId) {
                throw new BusinessException(1002, "无权确认该训练计划草稿");
            }
            return draft;
        } catch (JsonProcessingException e) {
            throw new BusinessException(1003, "训练计划草稿内容无效，请重新生成");
        }
    }

    public void consumeAfterCommit(long userId, String draftId, String key, CreatedPlan result) {
        if (draftId == null && key == null) {
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                try {
                    if (key != null) {
                        redis.opsForValue().set("idem:plan:" + userId + ":" + key,
                                json.writeValueAsString(result), Duration.ofMinutes(30));
                    }
                    if (draftId != null) {
                        redis.delete(draftKey(userId, draftId));
                    }
                } catch (DataAccessException | JsonProcessingException e) {
                    log.warn("训练计划已持久化，但清理草稿或缓存提交结果失败 planId={}", result.planId(), e);
                }
            }
        });
    }

    public CreatedPlan cachedResult(long userId, String key) {
        if (key == null) {
            return null;
        }
        String cached = redis.opsForValue().get("idem:plan:" + userId + ":" + key);
        if (cached == null) {
            return null;
        }
        try {
            return json.readValue(cached, CreatedPlan.class);
        } catch (JsonProcessingException e) {
            log.warn("训练计划提交结果缓存解析失败 userId={}", userId);
            return null;
        }
    }

    private static String draftKey(long userId, String draftId) {
        return "ai:draft:" + userId + ":" + draftId;
    }
}
