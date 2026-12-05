package com.classfit.config;

import com.classfit.interceptor.JwtTokenAdminInterceptor;
import com.classfit.interceptor.JwtTokenMpInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@RequiredArgsConstructor
public class WebMvcConfiguration implements WebMvcConfigurer {
    private final JwtTokenAdminInterceptor jwtTokenAdminInterceptor;
    private final JwtTokenMpInterceptor jwtTokenMpInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtTokenAdminInterceptor)
                .addPathPatterns("/admin/**")
                .excludePathPatterns("/admin/login");

        // 小程序端鉴权：公开接口（/venue /course /schedule /review/list /common/time）不在拦截范围
        registry.addInterceptor(jwtTokenMpInterceptor)
                .addPathPatterns(
                        "/user/**", "/payment/**", "/booking/**", "/waitlist/**",
                        "/card/**", "/coupon/**", "/points/**", "/training/**",
                        "/plan/**", "/group-buy/**", "/notification/**",
                        "/chat/**", "/coach/**", "/subscribe", "/upload",
                        "/review", "/review/my")
                .excludePathPatterns("/user/register", "/user/login", "/user/wxLogin");
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        // 本地上传文件访问（演示环境；生产替换为 OSS）
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:uploads/");
    }
}