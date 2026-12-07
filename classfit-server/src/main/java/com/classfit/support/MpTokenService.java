package com.classfit.support;

import com.classfit.constant.RedisConstant;
import com.classfit.entity.User;
import com.classfit.properties.JwtProperties;
import com.classfit.utils.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 小程序端 token 签发：terminal=mp，与白名单同步写入 Redis（文档 2.3）
 */
@Component
@RequiredArgsConstructor
public class MpTokenService {

    private static final long DEFAULT_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000;

    private final JwtProperties jwtProperties;
    private final MpSessionEpoch sessions;
    private final StringRedisTemplate stringRedisTemplate;

    public String issue(User user) {
        return issue(user, user.getRole());
    }

    public String issue(User user, Integer role) {
        Long userId = user.getId();
        String jti = UUID.randomUUID().toString().replace("-", "");
        Map<String, Object> claims = new HashMap<>();
        claims.put("userId", String.valueOf(userId));
        claims.put("role", role == null ? 0 : role);
        claims.put("terminal", "mp");
        claims.put("jti", jti);
        claims.put(MpSessionEpoch.CLAIM, sessions.current(user));

        long ttl = jwtProperties.getMpTtl() > 0 ? jwtProperties.getMpTtl() : DEFAULT_TTL_MILLIS;
        String token = JwtUtil.createJWT(jwtProperties.getAdminSecretKey(), ttl, claims);
        stringRedisTemplate.opsForValue().set(
                RedisConstant.LOGIN_TOKEN_KEY + jti,
                String.valueOf(userId),
                ttl,
                TimeUnit.MILLISECONDS);
        return token;
    }
}
