package com.classfit.support;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class MemberFreezePolicy {
    private final JdbcTemplate jdbc;

    public boolean isFrozen(Long userId, LocalDateTime now) {
        LocalDateTime until = jdbc.query("SELECT freeze_until FROM user WHERE id = ? AND deleted = 0",
                rs -> rs.next() ? rs.getObject(1, LocalDateTime.class) : null, userId);
        return until != null && until.isAfter(now);
    }
}
