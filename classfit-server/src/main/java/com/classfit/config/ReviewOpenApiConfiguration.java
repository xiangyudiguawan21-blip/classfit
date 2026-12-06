package com.classfit.config;

import com.classfit.dto.ReviewStatusDTO;
import com.classfit.dto.ReviewSubmitDTO;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class ReviewOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer reviewDebugExamples() {
        return openApi -> {
            var components = openApi.getComponents();
            if (components == null || components.getSchemas() == null) {
                return;
            }
            var schemas = components.getSchemas();
            var submit = schemas.get(ReviewSubmitDTO.class.getSimpleName());
            var audit = schemas.get(ReviewStatusDTO.class.getSimpleName());
            idExample(submit, "bookingId", "1847362910283746801", "请替换为本人已完成预约的 ID");
            idExample(audit, "id", "1847362910283747301", "请替换为管理员评价分页返回的 ID");
            examples(submit, Map.of("rating", 5, "content", "教练讲解清楚，节奏合适",
                    "tags", List.of("氛围好", "讲解清楚"), "anonymous", true));
            examples(audit, Map.of("status", 1, "reason", ""));
        };
    }

    private void examples(Schema<?> schema, Map<String, Object> values) {
        if (schema != null && schema.getProperties() != null) {
            values.forEach((key, value) -> {
                var property = schema.getProperties().get(key);
                if (property != null) {
                    property.setExample(value);
                }
            });
        }
    }

    private void idExample(Schema<?> schema, String key, String example, String description) {
        if (schema != null && schema.getProperties() != null && schema.getProperties().get(key) != null) {
            var property = schema.getProperties().get(key);
            property.setType("string");
            property.setFormat(null);
            property.setExample(example);
            property.setDescription(description);
        }
    }
}
