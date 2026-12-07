package com.classfit.config;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class ChatOpenApiConfiguration {
    @Bean
    GlobalOpenApiCustomizer chatWebSocketDocumentation() {
        return api -> {
            if (api.getPaths() == null || !api.getPaths().containsKey("/chat/sessions")) {
                return;
            }
            var operation = new Operation().operationId("chatWebSocket")
                    .summary("小程序 WebSocket 对话")
                    .description("使用 WebSocket 客户端连接 ws://服务地址/ws/chat?ticket=一次性票据。"
                            + "票据由会话列表返回，握手携带 Authorization。发送 type=chat 帧，收到六类对话事件。"
                            + "连接后每 15 秒发送 {\"type\":\"ping\"} 并接收 pong。")
                    .addTagsItem("AI 助手")
                    .addSecurityItem(new SecurityRequirement().addList("Authorization"))
                    .addParametersItem(new Parameter().in("query").name("ticket").required(true)
                            .description("一次性 WebSocket 票据，5 分钟有效").schema(new StringSchema()))
                    .addParametersItem(new Parameter().in("query").name("sessionId").required(false)
                            .description("续接本人的会话").schema(new StringSchema()))
                    .responses(new ApiResponses()
                            .addApiResponse("101", new ApiResponse().description("WebSocket 握手成功"))
                            .addApiResponse("401", new ApiResponse().description("登录状态或票据无效")));
            api.getPaths().addPathItem("/ws/chat", new PathItem().get(operation));
        };
    }
}
