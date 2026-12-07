package com.classfit.support;

import com.classfit.config.WechatNotificationProperties;
import com.classfit.config.WechatNotificationProperties.Template;
import com.classfit.exception.BusinessException;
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
        http = RestClient.builder().baseUrl(settings.getBaseUrl()).requestFactory(requests).build();
    }

    public String exchangeLoginCode(String code) {
        requireConfigured();
        JsonNode result;
        try {
            result = http.get().uri("/sns/jscode2session?appid={appId}&secret={secret}&js_code={code}&grant_type=authorization_code",
                    settings.getAppId(), settings.getAppSecret(), code).retrieve().body(JsonNode.class);
        } catch (RuntimeException e) {
            throw unavailable();
        }
        int error = result == null ? -1 : result.path("errcode").asInt(0);
        if (error == 40029 || error == 40163 || error == 40037) {
            throw new BusinessException(1003, "登录凭证无效，请重新授权");
        }
        String openid = result == null ? "" : result.path("openid").asText("");
        if (error != 0 || openid.isBlank() || openid.length() > 64) {
            throw unavailable();
        }
        return openid;
    }

    public String exchangePhoneCode(String code) {
        requireConfigured();
        JsonNode result;
        try {
            result = phoneRequest(token(), code);
            if (result != null && java.util.Set.of(40001, 40014, 42001).contains(result.path("errcode").asInt())) {
                invalidateToken();
                result = phoneRequest(token(), code);
            }
        } catch (RuntimeException e) {
            throw unavailable();
        }
        if (result == null) {
            throw unavailable();
        }
        int error = result.path("errcode").asInt(0);
        if (error == 40029 || error == 40163 || error == 40037) {
            throw new BusinessException(1501, "手机号授权已过期，请重新点击授权");
        }
        if (error != 0) {
            throw unavailable();
        }
        String phone = result.path("phone_info").path("purePhoneNumber").asText("");
        if (!"86".equals(result.path("phone_info").path("countryCode").asText()) || !phone.matches("1[3-9]\\d{9}")) {
            throw new BusinessException(1003, "仅支持绑定中国大陆手机号");
        }
        return phone;
    }

    private JsonNode phoneRequest(String token, String code) {
        return http.post().uri("/wxa/business/getuserphonenumber?access_token={token}", token)
                .contentType(MediaType.APPLICATION_JSON).body(Map.of("code", code))
                .retrieve().body(JsonNode.class);
    }

    private synchronized void invalidateToken() {
        refreshAt = Instant.EPOCH;
    }

    private void requireConfigured() {
        if (settings.getAppId() == null || settings.getAppId().isBlank()
                || settings.getAppSecret() == null || settings.getAppSecret().isBlank()) {
            throw new BusinessException(1501, "微信小程序服务未配置");
        }
    }

    private static BusinessException unavailable() {
        return new BusinessException(1501, "微信服务暂不可用，请稍后重试");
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
