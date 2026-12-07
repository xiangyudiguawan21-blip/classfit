package com.classfit.extension.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.function.Consumer;

@Component
public class ChatModel {
    private final ObjectMapper json;
    private final RestClient http;
    private final String endpoint;
    private final String model;
    private final String key;

    public record Invocation(String id, String name, String arguments) {}
    public record Answer(String content, String reasoning, List<Invocation> calls) {}

    public ChatModel(ObjectMapper json,
                     @Value("${classfit.ai.chat.endpoint:}") String endpoint,
                     @Value("${classfit.ai.chat.model:}") String model,
                     @Value("${classfit.ai.chat.api-key:}") String key) {
        this.json = json;
        this.endpoint = endpoint.strip();
        this.model = model.strip();
        this.key = key.strip();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(4));
        factory.setReadTimeout(Duration.ofSeconds(25));
        http = RestClient.builder().requestFactory(factory).build();
    }

    boolean configured() {
        return !endpoint.isBlank() && !model.isBlank();
    }

    Answer round(List<Map<String,Object>> messages, List<Map<String,Object>> tools, Consumer<String> delta) {
        if (!configured()) {
            throw new IllegalStateException("AI 对话模型配置为空");
        }
        Map<String,Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", true);
        body.put("max_tokens", 1000);
        if (!tools.isEmpty()) {
            body.put("tools", tools);
        }
        return http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM, MediaType.APPLICATION_JSON)
                .headers(headers -> {
                    if (!key.isBlank()) {
                        headers.setBearerAuth(key);
                    }
                }).body(body).exchange((request, response) -> {
                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new IOException("AI 模型请求异常");
                    }
                    var state = new State();
                    MediaType contentType = response.getHeaders().getContentType();
                    if (contentType != null && MediaType.APPLICATION_JSON.isCompatibleWith(contentType)) {
                        var message = json.readTree(response.getBody()).path("choices").path(0).path("message");
                        state.apply(message, delta);
                    } else {
                        long start = System.nanoTime();
                        try (var reader = new BufferedReader(new InputStreamReader(response.getBody(), StandardCharsets.UTF_8))) {
                            String line;
                            while ((line = reader.readLine()) != null) {
                                if (System.nanoTime() - start > Duration.ofSeconds(35).toNanos()) {
                                    throw new IOException("AI 模型处理超时");
                                }
                                if (!line.startsWith("data:")) {
                                    continue;
                                }
                                String data = line.substring(5).strip();
                                if ("[DONE]".equals(data)) {
                                    break;
                                }
                                state.apply(json.readTree(data).path("choices").path(0).path("delta"), delta);
                            }
                        }
                    }
                    return state.answer();
                });
    }

    private static final class State {
        private final StringBuilder content = new StringBuilder();
        private final StringBuilder reasoning = new StringBuilder();
        private final TreeMap<Integer, Pending> pending = new TreeMap<>();

        void apply(JsonNode message, Consumer<String> delta) throws IOException {
            if (message.isMissingNode() || message.isNull()) {
                return;
            }
            append(reasoning, message.path("reasoning_content").asText(""), 16000);
            String part = message.path("content").asText("");
            if (!part.isEmpty()) {
                append(content, part, 12000);
                delta.accept(part);
            }
            int index = 0;
            for (JsonNode tool : message.path("tool_calls")) {
                int slot = tool.path("index").asInt(index++);
                if (slot < 0 || slot >= 6) {
                    throw new IOException("AI 工具调用次数超限");
                }
                Pending call = pending.computeIfAbsent(slot, unused -> new Pending());
                append(call.id, tool.path("id").asText(""), 128);
                append(call.name, tool.path("function").path("name").asText(""), 80);
                append(call.args, tool.path("function").path("arguments").asText(""), 12000);
            }
        }

        Answer answer() throws IOException {
            if (content.isEmpty() && pending.isEmpty()) {
                throw new IOException("AI 模型没有返回可用内容");
            }
            return new Answer(content.toString(), reasoning.toString(), pending.values().stream()
                    .map(call -> new Invocation(call.id.toString(), call.name.toString(), call.args.toString())).toList());
        }

        private static void append(StringBuilder text, String delta, int max) throws IOException {
            if (text.length() + delta.length() > max) {
                throw new IOException("AI 模型响应过长");
            }
            text.append(delta);
        }
    }

    private static final class Pending {
        final StringBuilder id = new StringBuilder();
        final StringBuilder name = new StringBuilder();
        final StringBuilder args = new StringBuilder();
    }
}
