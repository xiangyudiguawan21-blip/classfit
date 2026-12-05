package com.classfit.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "classfit.jwt")
@Data
public class JwtProperties {
    private String adminSecretKey;
    private long adminTtl;
    private long mpTtl;
    private String adminTokenName;
}