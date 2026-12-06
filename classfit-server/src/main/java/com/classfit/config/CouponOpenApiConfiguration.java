package com.classfit.config;

import com.classfit.dto.CouponCreateDTO;
import com.classfit.dto.CouponReceiveDTO;
import com.classfit.dto.CouponStatusDTO;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.math.BigDecimal;
import java.util.Map;

@Configuration(proxyBeanMethods = false)
public class CouponOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer couponDebugExamples() {
        return openApi -> {
            var components = openApi.getComponents();
            if (components == null || components.getSchemas() == null) {
                return;
            }
            // Knife4j uses property examples to prefill its Debug tab request body.
            var schemas = components.getSchemas();
            examples(schemas.get(CouponCreateDTO.class.getSimpleName()), Map.of(
                    "name", "团课满45减15", "type", 1, "thresholdAmount", new BigDecimal("45.00"),
                    "discountAmount", new BigDecimal("15.00"), "discountRatio", new BigDecimal("0.90"),
                    "totalNum", 100, "validDays", 14, "perUserLimit", 1, "status", 1));
            idExample(schemas.get(CouponReceiveDTO.class.getSimpleName()), "couponId");
            idExample(schemas.get(CouponStatusDTO.class.getSimpleName()), "id");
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

    private void idExample(Schema<?> schema, String key) {
        if (schema != null && schema.getProperties() != null && schema.getProperties().get(key) != null) {
            var property = schema.getProperties().get(key);
            property.setType("string");
            property.setFormat(null);
            property.setExample("7001");
            property.setDescription("请替换为列表返回的券模板 ID");
        }
    }
}
