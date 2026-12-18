package com.classfit.aspect;

import com.classfit.annotation.Idempotent;
import com.classfit.context.BaseContext;
import com.classfit.exception.BusinessException;
import com.classfit.result.Result;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.aspectj.lang.ProceedingJoinPoint;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.HandlerMapping;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdempotentAspectTest {

    @Mock private StringRedisTemplate redisTemplate;
    @Mock private ValueOperations<String, String> valueOps;
    @Mock private ProceedingJoinPoint joinPoint;
    @Mock private Idempotent annotation;

    private IdempotentAspect aspect;

    @BeforeEach
    void setUp() {
        aspect = new IdempotentAspect(redisTemplate, new ObjectMapper());
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOps);
        lenient().when(annotation.biz()).thenReturn("booking");
        lenient().when(annotation.ttlSeconds()).thenReturn(600);
        lenient().when(annotation.pathVariable()).thenReturn("");
        BaseContext.setUserId(1003L);
    }

    @AfterEach
    void tearDown() {
        BaseContext.clear();
        RequestContextHolder.resetRequestAttributes();
    }

    private void bindRequest(String idemKey, Map<String, String> pathVars) {
        MockHttpServletRequest req = new MockHttpServletRequest();
        if (idemKey != null) {
            req.addHeader("Idempotency-Key", idemKey);
        }
        if (pathVars != null) {
            req.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, pathVars);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(req));
    }

    @Test
    void rejectsMissingInvalidLengthKeyAndUnauthenticated() {
        bindRequest(null, null);
        assertEquals(1003, assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation)).getCode());

        bindRequest("short", null);
        assertEquals(1003, assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation)).getCode());

        bindRequest("a".repeat(65), null);
        assertEquals(1003, assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation)).getCode());

        bindRequest("12345678-1234-4123-8123-1234567890ab", null);
        BaseContext.clear();
        assertEquals(1001, assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation)).getCode());
    }

    @Test
    void acquiresKeyCachesResultAndReplaysWithBigDecimalScale() throws Throwable {
        String uuid = "12345678-1234-4123-8123-1234567890ab";
        String redisKey = "idem:booking:1003:" + uuid;
        bindRequest(uuid, null);

        // First request acquires lock and caches Result
        when(valueOps.setIfAbsent(eq(redisKey), eq("PROCESSING"), eq(Duration.ofSeconds(600)))).thenReturn(true);
        when(joinPoint.proceed()).thenReturn(Result.success(Map.of("amount", new BigDecimal("49.00"))));

        Object first = aspect.around(joinPoint, annotation);
        assertInstanceOf(Result.class, first);
        verify(valueOps).set(eq(redisKey), contains("49.00"), eq(Duration.ofSeconds(600)));

        // Concurrent in-flight request gets 1208
        when(valueOps.setIfAbsent(eq(redisKey), eq("PROCESSING"), eq(Duration.ofSeconds(600)))).thenReturn(false);
        when(valueOps.get(redisKey)).thenReturn("PROCESSING");
        assertEquals(1208, assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation)).getCode());

        // Completed replay returns cached Result without invoking joinPoint again
        when(valueOps.get(redisKey)).thenReturn("{\"code\":0,\"msg\":\"ok\",\"data\":{\"amount\":49.00}}");
        Result<?> replay = (Result<?>) aspect.around(joinPoint, annotation);
        assertEquals(0, replay.getCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) replay.getData();
        assertEquals(new BigDecimal("49.00"), data.get("amount"));
        verify(joinPoint, times(1)).proceed();
    }

    @Test
    void releasesKeyOnFailureAndIncludesPathVariableScope() throws Throwable {
        String uuid = "12345678-1234-4123-8123-1234567890cd";
        when(annotation.biz()).thenReturn("refund");
        when(annotation.pathVariable()).thenReturn("id");
        bindRequest(uuid, Map.of("id", "90001"));

        String redisKey = "idem:refund:1003:90001:" + uuid;
        when(valueOps.setIfAbsent(eq(redisKey), eq("PROCESSING"), any())).thenReturn(true);
        when(joinPoint.proceed()).thenThrow(new BusinessException(1405, "不可退款"));

        BusinessException ex = assertThrows(BusinessException.class, () -> aspect.around(joinPoint, annotation));
        assertEquals(1405, ex.getCode());
        verify(redisTemplate).delete(redisKey);
    }
}
