package com.classfit.context;

public class BaseContext {
    private static final ThreadLocal<Long> threadLocalUserId = new ThreadLocal<>();
    private static final ThreadLocal<String> threadLocalJti = new ThreadLocal<>();

    public static void setUserId(Long userId) {
        threadLocalUserId.set(userId);
    }

    public static Long getUserId() {
        return threadLocalUserId.get();
    }

    public static void setJti(String jti) {
        threadLocalJti.set(jti);
    }

    public static String getJti() {
        return threadLocalJti.get();
    }

    // 必须在请求结束时清理，防止内存泄漏
    public static void clear() {
        threadLocalUserId.remove();
        threadLocalJti.remove();
    }
}