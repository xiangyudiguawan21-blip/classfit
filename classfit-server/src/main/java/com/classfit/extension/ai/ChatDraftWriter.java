package com.classfit.extension.ai;

import com.classfit.dto.PlanDTO.Item;
import com.classfit.support.PlanDrafts;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class ChatDraftWriter {
    private static final Set<String> GOALS = Set.of("减脂","增肌","塑形","体能");
    private static final Set<String> TYPES = Set.of("瑜伽","搏击","舞蹈","力量","单车","普拉提","其他");
    private static final DefaultRedisScript<Long> SAVE = new DefaultRedisScript<>("""
            redis.call('SET', KEYS[1], ARGV[1], 'EX', 1800)
            redis.call('SET', KEYS[2], ARGV[2], 'EX', 1800)
            return 1
            """, Long.class);

    private final Clock clock;
    private final Validator validator;
    private final ObjectMapper json;
    private final StringRedisTemplate redis;

    public record Input(String name, String goal, Integer weeks, List<Item> items) {}
    public record Preview(String draftId, LocalDateTime expireAt, String name, String goal, int weeks, List<Item> items) {}

    public Preview write(long userId, String sessionId, Input input) {
        int weeks = input.weeks == null ? 1 : input.weeks;
        if (input.name == null || input.name.isBlank() || input.name.length() > 100 || input.goal == null
                || !GOALS.contains(input.goal) || weeks < 1 || weeks > 12 || input.items == null
                || input.items.isEmpty() || input.items.size() > 28
                || input.items.stream().anyMatch(item -> item == null || !validator.validate(item).isEmpty()
                    || !TYPES.contains(item.courseType()))) {
            throw new IllegalArgumentException("训练计划草稿结构不符合要求");
        }
        String id = ChatStore.id("draft_");
        LocalDateTime expire = LocalDateTime.now(clock).plusMinutes(30);
        var draft = new PlanDrafts.Draft(userId, input.name, input.goal, weeks, input.items, sessionId, expire);
        try {
            redis.execute(SAVE, List.of("ai:draft:" + userId + ":" + id, "ai:draft:owner:" + id),
                    json.writeValueAsString(draft), Long.toString(userId));
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            throw new IllegalStateException("训练草稿保存失败", e);
        }
        return new Preview(id, expire, input.name, input.goal, weeks, input.items);
    }
}
