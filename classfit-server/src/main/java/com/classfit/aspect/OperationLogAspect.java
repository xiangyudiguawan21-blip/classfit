package com.classfit.aspect;

import com.classfit.annotation.AuditLog;
import com.classfit.properties.JwtProperties;
import com.classfit.result.Result;
import com.classfit.entity.OperationLog;
import com.classfit.mapper.OperationLogMapper;
import com.classfit.utils.JwtUtil;
import com.classfit.vo.AdminLoginVO;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.LocalDateTime;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperationLogAspect {

    private final JwtProperties jwtProperties;
    private final OperationLogMapper operationLogMapper;
    private final Clock clock;

    @Pointcut("@annotation(auditLog)")
    public void auditPointcut(AuditLog auditLog) {}

    // 注意：不能使用 @Async —— 异步线程取不到 RequestContextHolder，审计日志会全部丢失
    @AfterReturning(pointcut = "auditPointcut(auditLog)", returning = "result")
    public void doAfterReturning(JoinPoint joinPoint, AuditLog auditLog, Object result) {
        try {
            ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes == null) return;

            HttpServletRequest request = attributes.getRequest();

            Long operatorId = 0L;
            Integer operatorRole = 0;
            Object data = (result instanceof Result<?> r) ? r.getData() : null;
            if (data instanceof AdminLoginVO vo) {
                // 登录请求头中无 token，从登录返回值中提取操作人
                operatorId = Long.valueOf(vo.getAdminId());
                operatorRole = vo.getRole();
            } else {
                String token = request.getHeader(jwtProperties.getAdminTokenName());
                if (token != null && token.startsWith("Bearer ")) {
                    token = token.substring(7);
                }
                try {
                    Claims claims = JwtUtil.parseJWT(jwtProperties.getAdminSecretKey(), token);
                    operatorId = Long.valueOf(claims.get("userId", String.class));
                    operatorRole = claims.get("role", Integer.class);
                } catch (Exception ignored) {}
            }

            OperationLog logEntity = OperationLog.builder()
                    .operatorId(operatorId)
                    .operatorRole(operatorRole)
                    .operatorName("admin")
                    .action(auditLog.action())
                    .targetType(auditLog.targetType())
                    .detail("管理员操作: " + auditLog.action())
                    .ip(request.getRemoteAddr())
                    .userAgent(request.getHeader("User-Agent"))
                    .requestPath(request.getRequestURI())
                    .requestMethod(request.getMethod())
                    .resultCode(0)
                    .createTime(LocalDateTime.now(clock))
                    .build();

            operationLogMapper.insert(logEntity);
        } catch (Exception e) {
            log.error("写入审计日志失败", e);
        }
    }
}