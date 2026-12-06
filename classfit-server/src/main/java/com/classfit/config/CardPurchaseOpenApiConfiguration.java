package com.classfit.config;

import com.classfit.dto.CardPurchaseDTO;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class CardPurchaseOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer cardPurchaseDebugExample() {
        return openApi -> {
            var components = openApi.getComponents();
            if (components == null || components.getSchemas() == null) {
                return;
            }
            var request = components.getSchemas().get(CardPurchaseDTO.class.getSimpleName());
            if (request == null || request.getProperties() == null) {
                return;
            }
            // Knife4j uses property examples when it generates the Debug tab request body.
            describe(request, "type", 1, "1 次卡，2 月卡，3 年卡");
            describe(request, "credits", 10, "次卡次数，只能是 10、20 或 50。省略时默认 10，月卡和年卡可省略。");
            describe(request, "name", "10 次团课卡", "可选的显示名称，不改变卡类型或有效期");
            describe(request, "channel", 1, "支付渠道，当前只支持 1（模拟支付），可省略");
        };
    }

    private void describe(Schema<?> request, String field, Object example, String description) {
        var property = request.getProperties().get(field);
        if (property != null) {
            property.setExample(example);
            property.setDescription(description);
        }
    }
}
