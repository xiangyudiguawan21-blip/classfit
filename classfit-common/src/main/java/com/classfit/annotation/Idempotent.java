package com.classfit.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 幂等键保护（API 文档 2.7）
 * 客户端必须在请求头携带 Idempotency-Key；服务端 SET NX EX 预占：
 * 处理中重复请求返回 1208，已完成请求回放首次结果。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface Idempotent {

    /** 业务标识：booking / pay / coupon / group / join / waitlist / refund / plan / exchange */
    String biz();

    /** 结果缓存时长（秒），默认 10 分钟 */
    int ttlSeconds() default 600;

    /** 可选的路径参数名，用于按具体资源隔离幂等结果。 */
    String pathVariable() default "";
}
