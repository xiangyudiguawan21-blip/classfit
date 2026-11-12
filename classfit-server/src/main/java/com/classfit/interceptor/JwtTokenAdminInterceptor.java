package com.classfit.interceptor;

import com.classfit.constant.RedisConstant;
import com.classfit.properties.JwtProperties;
import com.classfit.result.Result;
import com.classfit.utils.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
@RequiredArgsConstructor
public class JwtTokenAdminInterceptor implements HandlerInterceptor {

    private final JwtProperties jwtProperties;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) return true;

        String token = request.getHeader(jwtProperties.getAdminTokenName());
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        if (token == null || token.isBlank()) {
            writeErrorResponse(response, 1001, "登录已过期，请重新登录");
            return false;
        }
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
            String jti = claims.get("jti", String.class);
            String terminal = claims.get("terminal", String.class);
            Integer role = claims.get("role", Integer.class);

            if (!"admin".equals(terminal) || role != 2) {
                writeErrorResponse(response, 1002, "无权限/角色不符");
                return false;
            }

            Boolean hasKey = stringRedisTemplate.hasKey(RedisConstant.LOGIN_TOKEN_KEY + jti);
            if (Boolean.FALSE.equals(hasKey)) {
                writeErrorResponse(response, 1001, "登录已过期，请重新登录");
                return false;
            }
            return true;
        } catch (Exception ex) {
            writeErrorResponse(response, 1001, "登录已过期，请重新登录");
            return false;
        }
    }

    private void writeErrorResponse(HttpServletResponse response, Integer code, String msg) throws Exception {
        response.setStatus(200);
        response.setContentType("application/json;charset=utf-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(code, msg)));
    }
}