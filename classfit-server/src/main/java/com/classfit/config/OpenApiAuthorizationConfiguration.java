package com.classfit.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.AntPathMatcher;

@Configuration(proxyBeanMethods = false)
public class OpenApiAuthorizationConfiguration {
    private static final String AUTHORIZATION = "Authorization";

    @Bean
    GlobalOpenApiCustomizer authorizationHeader() {
        var matcher = new AntPathMatcher();
        return openApi -> {
            if (openApi.getPaths() == null) {
                return;
            }
            boolean hasProtectedPaths = false;
            for (var path : openApi.getPaths().entrySet()) {
                if (WebMvcConfiguration.requiresAuthorization(path.getKey(), matcher)) {
                    path.getValue().readOperations()
                            .forEach(op -> op.addSecurityItem(new SecurityRequirement().addList(AUTHORIZATION)));
                    hasProtectedPaths = true;
                }
            }
            if (hasProtectedPaths) {
                if (openApi.getComponents() == null) {
                    openApi.setComponents(new Components());
                }
                // Knife4j 4.4 调试时按安全方案的名称生成请求头。
                openApi.getComponents().addSecuritySchemes(AUTHORIZATION, new SecurityScheme()
                        .type(SecurityScheme.Type.APIKEY)
                        .in(SecurityScheme.In.HEADER)
                        .name(AUTHORIZATION)
                        .description("使用当前端登录接口返回的 data.token，填入 Bearer <token>。"));
            }
        };
    }
}
