package com.classfit.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "classfit.oss")
@Data
public class OssProperties {
    /** OSS Endpoint，如 oss-cn-beijing.aliyuncs.com */
    private String endpoint;
    /** AccessKey ID */
    private String accessKeyId;
    /** AccessKey Secret */
    private String accessKeySecret;
    /** Bucket 名称 */
    private String bucket;
    /** 可选：自定义访问域名（CDN），留空则使用 bucket 默认公网域名 */
    private String customDomain;
}
