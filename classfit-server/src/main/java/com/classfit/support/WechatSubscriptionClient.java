package com.classfit.support;

import com.classfit.config.WechatNotificationProperties;
import com.classfit.config.WechatNotificationProperties.Template;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class WechatSubscriptionClient {
    private static final DateTimeFormatter DISPLAY_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final WechatNotificationProperties settings;
    private final Clock clock;
    private final RestClient http;

    private String accessToken;
    private Instant refreshAt = Instant.EPOCH;

    public WechatSubscriptionClient(WechatNotificationProperties settings, Clock clock) {
        this.settings = settings;
        this.clock = clock;
        var requests = new SimpleClientHttpRequestFactory();
        requests.setConnectTimeout(2000);
        requests.setReadTimeout(3000);
        http = RestClient.builder().baseUrl("https://api.weixin.qq.com").requestFactory(requests).build();
    }

    public synchronized String token() {
        Instant now = clock.instant();
        if (now.isBefore(refreshAt) && accessToken != null) {
            return accessToken;
        }
        JsonNode result = http.post().uri("/cgi-bin/stable_token").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("grant_type", "client_credential", "appid", settings.getAppId(),
                        "secret", settings.getAppSecret(), "force_refresh", false))
                .retrieve().body(JsonNode.class);
        if (result == null || !result.hasNonNull("access_token") || result.path("access_token").asText().isBlank()) {
            throw new IllegalStateException("无法获取微信访问凭证");
        }
        accessToken = result.path("access_token").asText();
        refreshAt = now.plusSeconds(Math.max(0, result.path("expires_in").asInt() - 60));
        return accessToken;
    }

    public int send(String token, String openid, Template template, NotificationOutbox.Message message) {
        Map<String, Map<String, String>> fields = new LinkedHashMap<>();
        template.getFields().forEach((name, field) -> {
            String value = switch (field) {
                case TITLE -> message.title();
                case CONTENT -> message.content();
                case TIME -> message.time() == null ? "" : DISPLAY_TIME.format(message.time());
                case BUSINESS_ID -> message.bizId().toString();
            };
            fields.put(name, Map.of("value", value));
        });
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("touser", openid);
        body.put("template_id", template.getId());
        body.put("data", fields);
        if (template.getPage() != null && !template.getPage().isBlank()) {
            body.put("page", template.getPage());
        }
        JsonNode response = http.post().uri(uri -> uri.path("/cgi-bin/message/subscribe/send")
                        .queryParam("access_token", token).build())
                .contentType(MediaType.APPLICATION_JSON).body(body).retrieve().body(JsonNode.class);
        return response == null ? -1 : response.path("errcode").asInt(-1);
    }
}
