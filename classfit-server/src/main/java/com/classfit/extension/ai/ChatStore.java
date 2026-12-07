package com.classfit.extension.ai;

import com.classfit.exception.BusinessException;
import com.classfit.extension.ai.ChatProtocol.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ChatStore {
    private static final long TTL = Duration.ofDays(30).toSeconds();
    private static final Duration TURN_LEASE = Duration.ofMinutes(3);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DefaultRedisScript<Long> SAVE = new DefaultRedisScript<>("""
            local owner = redis.call('HGET', KEYS[1], 'owner')
            if owner ~= ARGV[1] and (owner or ARGV[11] ~= '1') then return 0 end
            if not owner then redis.call('HSET', KEYS[1], 'owner', ARGV[1], 'title', ARGV[2], 'created', ARGV[3]) end
            redis.call('RPUSH', KEYS[2], ARGV[4], ARGV[5])
            redis.call('LTRIM', KEYS[2], -20, -1)
            redis.call('HINCRBY', KEYS[1], 'count', 2)
            redis.call('HSET', KEYS[1], 'last', ARGV[6], 'active', ARGV[3])
            redis.call('ZADD', KEYS[3], ARGV[7], ARGV[8])
            for i=1,3 do redis.call('EXPIRE', KEYS[i], ARGV[9]) end
            redis.call('ZREMRANGEBYSCORE', KEYS[3], '-inf', ARGV[10])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> DELETE = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[1], 'owner') ~= ARGV[1] then return 0 end
            redis.call('DEL', KEYS[1], KEYS[2])
            redis.call('ZREM', KEYS[3], ARGV[2])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> MATCH_DELETE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            return redis.call('DEL', KEYS[1])
            """, Long.class);
    private static final DefaultRedisScript<Long> RENEW = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            return redis.call('EXPIRE', KEYS[1], ARGV[2])
            """, Long.class);
    private static final DefaultRedisScript<Long> RATE = new DefaultRedisScript<>("""
            local count = redis.call('INCR', KEYS[1])
            if count == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            return count
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;

    public record Turn(String sessionId, boolean fresh, String lockToken, List<Message> prior) {}

    public Turn start(long user, String requested) {
        if (requested != null) {
            checkOwner(user, requested);
        }
        Long rate = redis.execute(RATE, List.of("chat:rate:" + user));
        if (rate != null && rate > 12) {
            throw new BusinessException(1202, "操作过于频繁，请稍后再试");
        }
        boolean fresh = requested == null;
        String session = fresh ? id("sess_") : requested;
        String token = UUID.randomUUID().toString();
        if (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock(session), token, TURN_LEASE))) {
            throw new BusinessException(1208, "该会话正在生成回复，请稍后重试");
        }
        try {
            return new Turn(session, fresh, token, fresh ? List.of() : messages(user, session));
        } catch (RuntimeException e) {
            unlock(session, token);
            throw e;
        }
    }

    public void unlock(Turn turn) {
        unlock(turn.sessionId(), turn.lockToken());
    }

    public void renew(Turn turn) {
        if (!Long.valueOf(1).equals(redis.execute(RENEW, List.of(lock(turn.sessionId())), turn.lockToken(),
                Long.toString(TURN_LEASE.toSeconds())))) {
            throw new BusinessException(1208, "执行锁已过期，请稍后重试");
        }
    }

    public void save(long user, Turn turn, Message question, Message reply) {
        long now = clock.millis();
        Long saved = redis.execute(SAVE, keys(user, turn.sessionId()), Long.toString(user), shortText(question.content(), 35),
                TIME.format(reply.createTime()), encode(question), encode(reply), shortText(reply.content(), 80),
                Long.toString(now), turn.sessionId(), Long.toString(TTL), Long.toString(now - TTL * 1000),
                turn.fresh() ? "1" : "0");
        if (!Long.valueOf(1).equals(saved)) {
            throw new BusinessException(1003, "会话不存在或已过期");
        }
    }

    public Sessions list(long user, int page, int size, String jti) {
        String key = index(user);
        redis.opsForZSet().removeRangeByScore(key, Double.NEGATIVE_INFINITY, clock.millis() - TTL * 1000);
        long total = Objects.requireNonNullElse(redis.opsForZSet().zCard(key), 0L);
        long start = ((long) page - 1) * size;
        var ids = redis.opsForZSet().reverseRange(key, start, start + size - 1);
        List<SessionRow> rows = new ArrayList<>();
        if (ids != null) {
            for (String id : ids) {
                var data = redis.opsForHash().entries(meta(id));
                if (!Long.toString(user).equals(data.get("owner"))) {
                    continue;
                }
                rows.add(new SessionRow(id, (String) data.get("title"), (String) data.get("last"),
                        Integer.parseInt((String) data.get("count")),
                        LocalDateTime.parse((String) data.get("active"), TIME),
                        LocalDateTime.parse((String) data.get("created"), TIME)));
            }
        }
        String ticket = id("wt_");
        redis.opsForValue().set("chat:ws:" + ticket, user + ":" + jti, Duration.ofMinutes(5));
        return new Sessions((int) total, (int) ((total + size - 1) / size), rows, ticket);
    }

    public boolean consumeTicket(long user, String jti, String ticket) {
        return ticket != null && ticket.matches("wt_[a-f0-9]{32}") && Long.valueOf(1).equals(redis.execute(
                MATCH_DELETE, List.of("chat:ws:" + ticket), user + ":" + jti));
    }

    public History history(long user, String session, int limit, String before) {
        var rows = messages(user, session);
        int end = rows.size();
        if (before != null) {
            for (int i = 0; i < rows.size(); i++) {
                if (before.equals(rows.get(i).messageId())) {
                    end = i;
                    return window(session, rows, end, limit);
                }
            }
            return new History(session, false, List.of());
        }
        return window(session, rows, end, limit);
    }

    private History window(String session, List<Message> rows, int end, int limit) {
        int start = Math.max(0, end - limit);
        return new History(session, start > 0, rows.subList(start, end));
    }

    public Deleted delete(long user, String session) {
        checkOwner(user, session);
        if (!Long.valueOf(1).equals(redis.execute(DELETE, keys(user, session), Long.toString(user), session))) {
            throw new BusinessException(1003, "会话不存在或已过期");
        }
        return new Deleted(session, true);
    }

    public void checkOwner(long user, String session) {
        Object owner = redis.opsForHash().get(meta(session), "owner");
        if (owner == null) {
            throw new BusinessException(1003, "会话不存在或已过期");
        }
        if (!Long.toString(user).equals(owner)) {
            throw new BusinessException(1002, "无权访问该会话");
        }
    }

    private List<Message> messages(long user, String session) {
        checkOwner(user, session);
        var rows = redis.opsForList().range("chat:session:" + session, 0, -1);
        return rows == null ? List.of() : rows.stream().map(this::decode).toList();
    }

    private Message decode(String text) {
        try {
            return json.readValue(text, Message.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("会话消息读取失败", e);
        }
    }

    private String encode(Message message) {
        try {
            return json.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("会话消息保存失败", e);
        }
    }

    private void unlock(String session, String token) {
        redis.execute(MATCH_DELETE, List.of(lock(session)), token);
    }

    private static String index(long user) { return "chat:sessions:" + user; }
    private static String meta(String session) { return "chat:session:meta:" + session; }
    private static String lock(String session) { return "chat:session:lock:" + session; }
    private static List<String> keys(long user, String session) {
        return List.of(meta(session), "chat:session:" + session, index(user));
    }

    public static String id(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "");
    }

    static String shortText(String value, int size) {
        return value.substring(0, value.offsetByCodePoints(0, Math.min(size, value.codePointCount(0, value.length()))));
    }
}
