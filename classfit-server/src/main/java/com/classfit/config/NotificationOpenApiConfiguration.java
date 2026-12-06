package com.classfit.config;

import com.classfit.dto.NotificationReadDTO;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class NotificationOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer notificationReadDebugExample() {
        return openApi -> {
            var components = openApi.getComponents();
            var schemas = components == null ? null : components.getSchemas();
            Schema<?> read = schemas == null ? null : schemas.get(NotificationReadDTO.class.getSimpleName());
            if (read != null && read.getProperties() != null) {
                var fields = read.getProperties();
                var ids = fields.get("ids");
                ids.setExample(List.of());
                if (ids.getItems() != null) {
                    ids.getItems().setType("string");
                    ids.getItems().setFormat(null);
                }
                fields.get("all").setExample(true);
                fields.get("type").setExample(5);
            }
        };
    }
}
