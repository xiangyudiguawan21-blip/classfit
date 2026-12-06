package com.classfit.support;

import com.classfit.constant.RedisConstant;
import com.classfit.mapper.UserMapper;
import com.classfit.properties.JwtProperties;
import com.classfit.utils.JwtUtil;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 公开接口的可选登录态解析：合法且未过期的 mp token 返回 userId，否则返回 null。
 * 用于 3.3 课表等"公开但携带 token 时返回个性化状态"的接口。
 */
@Component
@RequiredArgsConstructor
public class AuthHelper {

    private final JwtProperties jwtProperties;
    private final UserMapper users;
    private final MpSessionEpoch sessions;
    private final StringRedisTemplate stringRedisTemplate;

    public Long optionalMpUserId() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return null;
        }
        HttpServletRequest request = attributes.getRequest();
        String token = request.getHeader(jwtProperties.getAdminTokenName());
        if (token == null || token.isBlank()) {
            return null;
        }
        if (token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
            if (!"mp".equals(claims.get("terminal", String.class))) {
                return null;
            }
            String jti = claims.get("jti", String.class);
            if (!Boolean.TRUE.equals(stringRedisTemplate.hasKey(RedisConstant.LOGIN_TOKEN_KEY + jti))) {
                return null;
            }
            Long id = Long.valueOf(claims.get("userId", String.class));
            var user = users.selectById(id);
            return user != null && Integer.valueOf(1).equals(user.getStatus()) && sessions.matches(user, claims)
                    ? id : null;
        } catch (Exception e) {
            return null;
        }
    }
}
