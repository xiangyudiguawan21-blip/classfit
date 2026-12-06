package com.classfit.aspect;

import com.classfit.annotation.Idempotent;
import com.classfit.constant.RedisConstant;
import com.classfit.context.BaseContext;
import com.classfit.exception.BusinessException;
import com.classfit.result.Result;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;

import java.time.Duration;

/**
 * 幂等键切面：SET NX EX 预占 -> 执行业务 -> 缓存结果；
 * 处理中重复请求 1208，已完成请求回放首次结果，业务失败释放占位允许重试。
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
public class IdempotentAspect {

    private static final String PROCESSING = "PROCESSING";
    private static final String HEADER = "Idempotency-Key";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    @Around("@annotation(idempotent)")
    public Object around(ProceedingJoinPoint joinPoint, Idempotent idempotent) throws Throwable {
        String clientKey = resolveClientKey();
        Long userId = BaseContext.getUserId();
        if (userId == null) {
            throw new BusinessException(1001, "登录已过期，请重新登录");
        }

        String redisKey = RedisConstant.IDEM_PREFIX + idempotent.biz() + ":" + userId + resourceScope(idempotent.pathVariable()) + ":" + clientKey;
        Duration ttl = Duration.ofSeconds(idempotent.ttlSeconds());

        Boolean acquired = stringRedisTemplate.opsForValue().setIfAbsent(redisKey, PROCESSING, ttl);
        if (!Boolean.TRUE.equals(acquired)) {
            String cached = stringRedisTemplate.opsForValue().get(redisKey);
            if (cached == null || PROCESSING.equals(cached)) {
                throw new BusinessException(1208, "系统繁忙，请重试");
            }
            // 保留金额小数位（49.00 不能回放成 49.0）
            return objectMapper.readerFor(Result.class)
                    .with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                    .readValue(cached);
        }

        try {
            Object result = joinPoint.proceed();
            if (result instanceof Result<?> r) {
                stringRedisTemplate.opsForValue().set(redisKey, objectMapper.writeValueAsString(r), ttl);
            }
            return result;
        } catch (Throwable ex) {
            // 业务失败释放占位，允许客户端复用同一 key 重试
            stringRedisTemplate.delete(redisKey);
            throw ex;
        }
    }

    private String resourceScope(String variableName) {
        if (variableName.isEmpty()) {
            return "";
        }
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        Object variables = attributes == null ? null
                : attributes.getRequest().getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (variables instanceof Map<?, ?> pathVariables && pathVariables.get(variableName) != null) {
            return ":" + pathVariables.get(variableName);
        }
        throw new IllegalStateException("Missing idempotency path variable " + variableName);
    }

    private String resolveClientKey() {
        ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        String clientKey = attributes == null ? null : attributes.getRequest().getHeader(HEADER);
        if (clientKey == null || clientKey.isBlank()) {
            throw new BusinessException(1003, "缺少幂等键 Idempotency-Key");
        }
        if (clientKey.length() < 8 || clientKey.length() > 64) {
            throw new BusinessException(1003, "幂等键长度需在 8~64 位之间");
        }
        return clientKey;
    }
}
