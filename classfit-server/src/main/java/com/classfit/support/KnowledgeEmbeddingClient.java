package com.classfit.support;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Component
public class KnowledgeEmbeddingClient {
    private final RestClient http;
    private final String endpoint;
    private final String apiKey;
    private final String model;

    public KnowledgeEmbeddingClient(
            @Value("${classfit.knowledge.embedding.endpoint:}") String endpoint,
            @Value("${classfit.knowledge.embedding.api-key:}") String apiKey,
            @Value("${classfit.knowledge.embedding.model:bge-m3}") String model) {
        this.endpoint = endpoint.strip();
        this.apiKey = apiKey.strip();
        this.model = model.strip();
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(35));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    public String model() {
        return model;
    }

    public List<String> embed(List<String> input) {
        if (endpoint.isEmpty() || model.isEmpty() || model.length() > 64) {
            throw new IllegalStateException("未正确配置 Embedding 地址或模型");
        }
        JsonNode response;
        try {
            response = http.post().uri(endpoint).contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        if (!apiKey.isEmpty()) {
                            headers.setBearerAuth(apiKey);
                        }
                    })
                    .body(Map.of("model", model, "input", input))
                    .retrieve().body(JsonNode.class);
        } catch (RuntimeException ex) {
            throw new IllegalStateException("Embedding 服务请求失败，请检查模型与服务配置");
        }
        var result = new ArrayList<>(Collections.nCopies(input.size(), ""));
        JsonNode data = response == null ? null : response.path("data");
        if (data == null || !data.isArray() || data.size() != result.size()) {
            throw new IllegalStateException("Embedding 返回的向量数量不正确");
        }
        int dimension = data.get(0).path("embedding").size();
        for (JsonNode row : data) {
            JsonNode position = row.path("index");
            int index = position.asInt(-1);
            var vector = row.path("embedding");
            if (!position.isIntegralNumber() || index < 0 || index >= result.size() || !result.get(index).isEmpty()
                    || !vector.isArray() || dimension == 0 || dimension > 4096 || vector.size() != dimension) {
                throw new IllegalStateException("Embedding 返回了无效向量");
            }
            for (JsonNode value : vector) {
                if (!value.isNumber() || !Double.isFinite(value.doubleValue())) {
                    throw new IllegalStateException("Embedding 返回了无效数值");
                }
            }
            result.set(index, vector.toString());
        }
        return result;
    }
}
