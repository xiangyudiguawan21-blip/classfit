package com.classfit.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

@Data
@Component
@ConfigurationProperties(prefix = "classfit.notification.wechat")
public class WechatNotificationProperties {
    private boolean enabled;
    private String appId;
    private String appSecret;
    private String baseUrl = "https://api.weixin.qq.com";
    private Map<String, Template> templates = Map.of();

    @Data
    public static class Template {
        private String id;
        private String page;
        private Map<String, Field> fields = Map.of();
    }

    public enum Field {
        TITLE, CONTENT, TIME, BUSINESS_ID
    }
}
