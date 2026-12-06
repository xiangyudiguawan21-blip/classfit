package com.classfit.config;

import com.classfit.interceptor.JwtTokenAdminInterceptor;
import com.classfit.interceptor.JwtTokenMpInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.PathMatcher;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfiguration implements WebMvcConfigurer {
    private static final String ADMIN_PATH = "/admin/**";
    private static final String ADMIN_LOGIN = "/admin/login";
    private static final List<String> MP_PATHS = List.of(
            "/user/**", "/payment/**", "/booking/**", "/waitlist/**",
            "/card/**", "/coupon/**", "/points/**", "/training/**",
            "/plan/**", "/group-buy/**", "/notification/**",
            "/chat/**", "/coach/**", "/subscribe", "/upload", "/review", "/review/my");
    private static final List<String> MP_PUBLIC_PATHS = List.of("/user/register", "/user/login", "/user/wxLogin");

    private final JwtTokenAdminInterceptor jwtTokenAdminInterceptor;
    private final JwtTokenMpInterceptor jwtTokenMpInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtTokenAdminInterceptor)
                .addPathPatterns(ADMIN_PATH).excludePathPatterns(ADMIN_LOGIN);

        registry.addInterceptor(jwtTokenMpInterceptor)
                .addPathPatterns(MP_PATHS).excludePathPatterns(MP_PUBLIC_PATHS);
    }

    static boolean requiresAuthorization(String path, PathMatcher matcher) {
        if (matcher.match(ADMIN_PATH, path)) {
            return !ADMIN_LOGIN.equals(path);
        }
        return !MP_PUBLIC_PATHS.contains(path) && MP_PATHS.stream().anyMatch(pattern -> matcher.match(pattern, path));
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 历史本地文件访问（文件存储已切换为阿里云OSS，保留映射兼容旧数据）
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:uploads/");
    }
}
