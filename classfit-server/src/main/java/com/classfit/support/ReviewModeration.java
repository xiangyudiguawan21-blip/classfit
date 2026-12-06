package com.classfit.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Component
public class ReviewModeration {
    private final JdbcTemplate jdbc;
    private final List<String> blockedTerms;

    public ReviewModeration(JdbcTemplate jdbc,
            @Value("${classfit.review.blocked-terms:加微信,加群返现,代刷评价}") String blockedTerms) {
        this.jdbc = jdbc;
        this.blockedTerms = Arrays.stream(blockedTerms.split(","))
                .map(this::normalize).filter(term -> !term.isBlank()).toList();
    }

    public String hiddenReason(Long userId, String content, List<String> tags, LocalDateTime now) {
        String text = normalize(content + " " + String.join(" ", tags));
        if (blockedTerms.stream().anyMatch(text::contains)) {
            return "含敏感词";
        }
        Long recent = jdbc.queryForObject("""
                SELECT COUNT(*) FROM review WHERE user_id = ? AND deleted = 0 AND create_time >= ?
                """, Long.class, userId, now.minusMinutes(1));
        if (recent != null && recent >= 5) {
            return "短时间内重复提交多条评价";
        }
        if (content.isBlank()) {
            return "";
        }
        Long matching = jdbc.queryForObject("""
                SELECT COUNT(*) FROM review WHERE user_id = ? AND deleted = 0 AND create_time >= ?
                  AND content = ?
                """, Long.class, userId, now.minusDays(1), content);
        return matching != null && matching >= 2 ? "重复评价内容" : "";
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
                .replaceAll("(?U)\\s+", "");
    }
}
