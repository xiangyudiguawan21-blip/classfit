package com.classfit.service;

import com.classfit.entity.CourseSchedule;
import com.classfit.extension.ai.AgentToolPort;
import com.classfit.extension.ai.ChatProtocol.Location;
import com.classfit.extension.ai.ChatProtocol.Source;
import com.classfit.mapper.CourseScheduleMapper;
import com.classfit.support.KnowledgeEmbeddingClient;
import com.classfit.support.ScheduleCapacity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatToolQueries implements AgentToolPort {
    private static final Pattern WORDS = Pattern.compile("[\\p{IsHan}]+|[A-Za-z0-9]{2,}");
    private final JdbcTemplate jdbc;
    private final ScheduleCapacity capacity;
    private final CourseScheduleMapper schedules;
    private final KnowledgeEmbeddingClient embedding;
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final Clock clock;

    @Override
    public List<Map<String,Object>> searchSchedules(Integer type, LocalDate date, String timeRange, Location location) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate start = date == null ? now.toLocalDate() : date;
        if (start.isBefore(now.toLocalDate()) || start.isAfter(now.toLocalDate().plusDays(30))) {
            return List.of();
        }
        LocalDateTime from = start.atStartOfDay();
        LocalDateTime to = start.plusDays(date == null ? 7 : 1).atStartOfDay();
        if (timeRange != null && timeRange.matches("[0-9]{2}:[0-9]{2}-[0-9]{2}:[0-9]{2}")) {
            from = start.atTime(LocalTime.parse(timeRange.substring(0,5)));
            to = start.atTime(LocalTime.parse(timeRange.substring(6)));
        }
        Double lat = location == null ? null : location.latitude();
        Double lon = location == null ? null : location.longitude();
        return jdbc.query("""
                SELECT s.id FROM course_schedule s JOIN course c ON c.id = s.course_id
                JOIN venue v ON v.id = s.venue_id AND v.deleted = 0 AND v.status = 1
                WHERE s.deleted = 0 AND s.status = 1 AND s.sale_time <= ? AND s.start_time > ?
                  AND s.start_time >= ? AND s.start_time < ? AND c.deleted = 0 AND c.status = 1 AND c.audit_status = 2
                  AND (? IS NULL OR c.type = ?)
                ORDER BY CASE WHEN ? IS NULL THEN 0
                   ELSE COALESCE(POW(v.latitude-?, 2)+POW(v.longitude-?, 2), 100000) END, s.start_time, s.id LIMIT 24
                """, (rs, i) -> rs.getLong(1), now, now, from, to, type, type, lat, lat, lon).stream()
                .map(this::availability).filter(row -> Boolean.TRUE.equals(row.get("available"))).limit(8).toList();
    }

    @Override
    public Map<String,Object> availability(long id) {
        CourseSchedule s = schedules.selectById(id);
        LocalDateTime now = LocalDateTime.now(clock);
        if (s == null || s.getStatus() > 2 || !s.getStartTime().isAfter(now)) {
            return Map.of("available", false);
        }
        var names = jdbc.queryForList("""
                SELECT c.name AS courseName, v.name AS venueName
                FROM course c JOIN venue v ON v.id = ? AND v.deleted = 0 AND v.status = 1
                WHERE c.id = ? AND c.deleted = 0 AND c.status = 1 AND c.audit_status = 2
                """, s.getVenueId(), s.getCourseId());
        if (names.isEmpty()) {
            return Map.of("available", false);
        }
        int left = capacity.available(s, now);
        var result = new LinkedHashMap<>(names.get(0));
        result.put("scheduleId", Long.toString(id));
        result.put("startTime", s.getStartTime());
        result.put("price", s.getPrice());
        result.put("remain", left);
        result.put("available", s.getStatus() == 1 && left > 0 && !s.getSaleTime().isAfter(now));
        return result;
    }

    @Override
    public Map<String,Object> usableAssets(long userId) {
        LocalDateTime now = LocalDateTime.now(clock);
        var cards = jdbc.queryForList("""
                SELECT name, type, CASE WHEN type = 1 THEN total_credits - used_credits END AS remainingCredits
                FROM membership_card WHERE user_id = ? AND status = 1 AND deleted = 0
                  AND (valid_until IS NULL OR valid_until > ?) AND (valid_from IS NULL OR valid_from <= ?)
                  AND (type <> 1 OR total_credits > used_credits) LIMIT 12
                """, userId, now, now);
        var coupons = jdbc.queryForList("""
                SELECT c.name, c.type, c.threshold_amount AS thresholdAmount, c.discount_amount AS discountAmount,
                       c.discount_ratio AS discountRatio
                FROM user_coupon uc JOIN coupon c ON c.id = uc.coupon_id AND c.deleted = 0
                WHERE uc.user_id = ? AND uc.deleted = 0 AND uc.status = 0 AND uc.expired_at > ? LIMIT 12
                """, userId, now);
        return Map.of("cards", cards, "coupons", coupons);
    }

    @Override
    public Integer points(long userId) {
        return jdbc.queryForObject("SELECT points FROM user WHERE id = ? AND deleted = 0 AND status = 1",
                Integer.class, userId);
    }

    private record Chunk(String docId, String title, String content, String vectorKey, String model) {}
    private record Match(Chunk chunk, double score) {}

    @Override
    public Knowledge searchKnowledge(String query, boolean useVectors) {
        List<Chunk> chunks = jdbc.query("""
                SELECT CAST(d.id AS CHAR) AS doc_id, d.title, c.content, c.vector_key, c.embedding_model AS model
                FROM knowledge_chunk c JOIN knowledge_doc d ON d.id = c.doc_id
                WHERE c.deleted = 0 AND d.deleted = 0 AND d.publish_status = 1 AND d.index_status = 2
                ORDER BY d.publish_time DESC, d.id, c.chunk_index LIMIT 500
                """, DataClassRowMapper.newInstance(Chunk.class));
        if (chunks.isEmpty()) {
            return new Knowledge(List.of(), List.of(), !useVectors);
        }
        if (useVectors) {
            try {
                List<Chunk> eligible = chunks.stream().filter(c -> embedding.model().equals(c.model)
                        && c.vectorKey.startsWith("kb:vec:")).toList();
                if (!eligible.isEmpty()) {
                    JsonNode vector = json.readTree(embedding.embed(List.of(query)).get(0));
                    var encoded = redis.opsForValue().multiGet(eligible.stream().map(Chunk::vectorKey).toList());
                    List<Match> matches = new ArrayList<>();
                    for (int i = 0; encoded != null && i < encoded.size(); i++) {
                        if (encoded.get(i) != null) {
                            double score = cosine(vector, json.readTree(encoded.get(i)));
                            if (score > 0.15) {
                                matches.add(new Match(eligible.get(i), score));
                            }
                        }
                    }
                    if (!matches.isEmpty()) {
                        return rank(matches, false);
                    }
                }
            } catch (Exception ignored) {
                // Redis 或向量服务不可用时仍可检索已发布切片的正文。
            }
        }
        Set<String> terms = terms(query);
        var matches = chunks.stream().map(chunk -> {
            var text = (chunk.title + " " + chunk.content).toLowerCase(Locale.ROOT);
            long hits = terms.stream().filter(text::contains).count();
            return new Match(chunk, hits == 0 ? 0 : (double) hits / terms.size());
        }).filter(match -> match.score > 0).toList();
        return rank(matches, true);
    }

    private static Knowledge rank(List<Match> results, boolean degraded) {
        var ranked = results.stream().sorted(Comparator.comparingDouble(Match::score).reversed()).limit(4).toList();
        var sources = ranked.stream().map(m -> new Source(m.chunk.docId, m.chunk.title, Math.round(m.score * 100.0) / 100.0))
                .collect(Collectors.toMap(Source::docId, source -> source, (first, next) -> first, LinkedHashMap::new));
        var passages = ranked.stream().map(m -> m.chunk.content.substring(0, Math.min(m.chunk.content.length(), 650))).toList();
        return new Knowledge(List.copyOf(sources.values()), passages, degraded);
    }

    private static Set<String> terms(String query) {
        Set<String> words = new LinkedHashSet<>();
        var matcher = WORDS.matcher(query.toLowerCase(Locale.ROOT));
        while (matcher.find()) {
            String token = matcher.group();
            if (Character.UnicodeScript.of(token.codePointAt(0)) == Character.UnicodeScript.HAN && token.length() > 2) {
                for (int i = 0; i + 1 < token.length() && words.size() < 30; i++) {
                    words.add(token.substring(i, i+2));
                }
            } else if (words.size() < 30) {
                words.add(token);
            }
        }
        return words;
    }

    private static double cosine(JsonNode a, JsonNode b) {
        if (!a.isArray() || !b.isArray() || a.size() != b.size()) {
            return 0;
        }
        double dot = 0, left = 0, right = 0;
        for (int i = 0; i < a.size(); i++) {
            double x = a.get(i).asDouble(), y = b.get(i).asDouble();
            dot += x*y;
            left += x*x;
            right += y*y;
        }
        return left > 0 && right > 0 ? dot / Math.sqrt(left*right) : 0;
    }
}
