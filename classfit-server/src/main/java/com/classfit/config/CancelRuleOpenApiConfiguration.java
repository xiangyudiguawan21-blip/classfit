package com.classfit.config;

import com.classfit.dto.CancelRuleUpdateDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class CancelRuleOpenApiConfiguration {
    public static final String RULES_EXAMPLE = """
            [
              {"id":"6001","name":"开课前24小时及以上免费取消","hoursBefore":24,"feeRatio":0.00,"deductCredits":false,"sort":1,"enabled":true},
              {"id":"6002","name":"开课前12至24小时取消","hoursBefore":12,"feeRatio":0.30,"deductCredits":false,"sort":2,"enabled":true},
              {"id":"6003","name":"开课前不足12小时取消","hoursBefore":0,"feeRatio":0.50,"deductCredits":false,"sort":3,"enabled":true}
            ]
            """;
    public static final String REQUEST_EXAMPLE = "{\"rules\":" + RULES_EXAMPLE + "}";

    @Bean
    GlobalOpenApiCustomizer cancelRuleDebugExample(ObjectMapper mapper) throws JsonProcessingException {
        var example = mapper.readTree(RULES_EXAMPLE);
        return openApi -> {
            var components = openApi.getComponents();
            if (components == null || components.getSchemas() == null) {
                return;
            }
            var request = components.getSchemas().get(CancelRuleUpdateDTO.class.getSimpleName());
            if (request != null && request.getProperties() != null && request.getProperties().get("rules") instanceof Schema<?> rules) {
                // Knife4j 4.4 uses property examples to populate the Debug tab.
                rules.setExample(example);
            }
        };
    }
}
