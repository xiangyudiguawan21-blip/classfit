package com.classfit.interceptor;

import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.entity.User;
import com.classfit.mapper.UserMapper;
import com.classfit.properties.JwtProperties;
import com.classfit.result.Result;
import com.classfit.support.MpSessionEpoch;
import com.classfit.utils.JwtUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.AsyncHandlerInterceptor;

/**
 * 小程序端 JWT 拦截器（terminal=mp，role=0/1），与管理端共用签名密钥与 Redis 白名单。
 * 账号被禁用时，仅 GET /user/info 与 POST /user/logout 放行，其余返回 1004（文档 2.3）。
 */
@Component
@RequiredArgsConstructor
public class JwtTokenMpInterceptor implements AsyncHandlerInterceptor {

    private final JwtProperties jwtProperties;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final UserMapper userMapper;
    private final MpSessionEpoch sessions;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!(handler instanceof HandlerMethod)) return true;

        String token = request.getHeader(jwtProperties.getAdminTokenName());
        if (token != null && token.startsWith("Bearer ")) {
            token = token.substring(7);
        }
        try {
            Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
            String jti = claims.get("jti", String.class);
            String terminal = claims.get("terminal", String.class);
            Integer role = claims.get("role", Integer.class);
            String userIdStr = claims.get("userId", String.class);

            if (!"mp".equals(terminal) || role == null || (role != 0 && role != 1)) {
                writeErrorResponse(response, 1002, "无权限/角色不符");
                return false;
            }

            Boolean hasKey = stringRedisTemplate.hasKey(RedisConstant.LOGIN_TOKEN_KEY + jti);
            if (Boolean.FALSE.equals(hasKey)) {
                writeErrorResponse(response, 1001, "登录已过期，请重新登录");
                return false;
            }

            Long userId = Long.valueOf(userIdStr);
            User user = userMapper.selectById(userId);
            if (user == null) {
                writeErrorResponse(response, 1004, "账号已被禁用");
                return false;
            }
            if (user.getStatus() != null && user.getStatus() == 0 && !isDisabledAccountAllowed(request)) {
                writeErrorResponse(response, 1004, "账号已被禁用");
                return false;
            }

            if (!Integer.valueOf(0).equals(user.getStatus()) && !sessions.matches(user, claims)) {
                stringRedisTemplate.delete(RedisConstant.LOGIN_TOKEN_KEY + jti);
                writeErrorResponse(response, 1001, "登录已过期，请重新登录");
                return false;
            }

            if (request.getServletPath().startsWith("/coach/") && role != 1) {
                writeErrorResponse(response, 1002, "仅教练可访问");
                return false;
            }

            BaseContext.setUserId(userId);
            BaseContext.setJti(jti);
            return true;
        } catch (Exception ex) {
            writeErrorResponse(response, 1001, "登录已过期，请重新登录");
            return false;
        }
    }

    private boolean isDisabledAccountAllowed(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String method = request.getMethod();
        return ("/user/info".equals(uri) && "GET".equalsIgnoreCase(method))
                || ("/user/logout".equals(uri) && "POST".equalsIgnoreCase(method));
    }

    @Override
    public void afterConcurrentHandlingStarted(HttpServletRequest request, HttpServletResponse response, Object handler) {
        BaseContext.clear();
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        BaseContext.clear();
    }

    private void writeErrorResponse(HttpServletResponse response, Integer code, String msg) throws Exception {
        response.setStatus(200);
        response.setContentType("application/json;charset=utf-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(code, msg)));
    }
}
