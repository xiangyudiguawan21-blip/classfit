package com.classfit.interceptor;

import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.entity.User;
import com.classfit.mapper.UserMapper;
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
    private final UserMapper userMapper;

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

            if (!"admin".equals(terminal) || !Integer.valueOf(2).equals(role)) {
                writeErrorResponse(response, 1002, "无权限/角色不符");
                return false;
            }

            Boolean hasKey = stringRedisTemplate.hasKey(RedisConstant.LOGIN_TOKEN_KEY + jti);
            if (Boolean.FALSE.equals(hasKey)) {
                writeErrorResponse(response, 1001, "登录已过期，请重新登录");
                return false;
            }

            // 账号被停用后即时失效（API 文档 2.3：禁用账号全部返回 1004）
            User user = userMapper.selectById(Long.valueOf(userIdStr));
            if (user == null || user.getStatus() == null || user.getStatus() == 0) {
                writeErrorResponse(response, 1004, "管理员账号已停用");
                return false;
            }

            // ★ 解析成功，存入 ThreadLocal
            BaseContext.setUserId(Long.valueOf(userIdStr));
            BaseContext.setJti(jti);

            return true;
        } catch (Exception ex) {
            writeErrorResponse(response, 1001, "登录已过期，请重新登录");
            return false;
        }
    }

    // ★ 请求处理完毕后清理 ThreadLocal
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        BaseContext.clear();
    }

    private void writeErrorResponse(HttpServletResponse response, Integer code, String msg) throws Exception {
        response.setStatus(200);
        response.setContentType("application/json;charset=utf-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(code, msg)));
    }
}