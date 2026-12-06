package com.classfit.config;

import com.classfit.dto.AdminMemberStatusDTO;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class AdminMemberOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer adminMemberSchema() {
        return openApi -> {
            var components = openApi.getComponents();
            var schemas = components == null ? null : components.getSchemas();
            Schema<?> body = schemas == null ? null : schemas.get(AdminMemberStatusDTO.class.getSimpleName());
            if (body == null || body.getProperties() == null) {
                return;
            }
            var fields = body.getProperties();
            fields.get("id").setType("string");
            fields.get("id").setFormat(null);
            fields.get("id").setDescription("会员分页返回的用户 ID，保留 JSON 引号");
            fields.get("freezeUntil").setDescription("省略时保留原值，传 null 解除冻结");
            fields.get("creditScore").setDescription("可选，省略时保留原值");
        };
    }
}
