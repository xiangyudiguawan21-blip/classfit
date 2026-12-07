package com.classfit.extension.ai;

import com.classfit.constant.RedisConstant;
import com.classfit.mapper.UserMapper;
import com.classfit.properties.JwtProperties;
import com.classfit.support.MpSessionEpoch;
import com.classfit.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Clock;

@Component
@RequiredArgsConstructor
public class ChatSocketAuth {
    private final JwtProperties properties;
    private final StringRedisTemplate redis;
    private final UserMapper users;
    private final MpSessionEpoch sessionEpoch;
    private final Clock clock;

    public record Login(long userId, String jti, Claims claims) {}

    public Login authenticate(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            return null;
        }
        try {
            Claims claims = JwtUtil.parseJWT(properties.getAdminSecretKey(), header.substring(7));
            String jti = claims.get("jti", String.class);
            Integer role = claims.get("role", Integer.class);
            if (jti == null || !"mp".equals(claims.get("terminal", String.class))
                    || role == null || (role != 0 && role != 1)) {
                return null;
            }
            long user = Long.parseLong(claims.get("userId", String.class));
            Login login = new Login(user, jti, claims);
            return active(login) ? login : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public boolean active(Login login) {
        var expiry = login.claims.getExpiration();
        if (expiry == null || !expiry.toInstant().isAfter(clock.instant())
                || !Boolean.TRUE.equals(redis.hasKey(RedisConstant.LOGIN_TOKEN_KEY + login.jti))) {
            return false;
        }
        var user = users.selectById(login.userId);
        return user != null && Integer.valueOf(1).equals(user.getStatus()) && sessionEpoch.matches(user, login.claims);
    }
}
