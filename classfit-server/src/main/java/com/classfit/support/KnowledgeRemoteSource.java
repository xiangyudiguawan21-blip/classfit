package com.classfit.support;

import com.classfit.exception.BusinessException;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.impl.client.HttpClients;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

@Component
public class KnowledgeRemoteSource {
    public static final int MAX_BYTES = 10 * 1024 * 1024;

    public record Document(String filename, String source, byte[] body) {}

    public Document fetch(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            throw remoteFailure();
        }
        String scheme = uri.getScheme();
        if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)
                || uri.getHost() == null || uri.getUserInfo() != null
                || (uri.getPort() != -1 && uri.getPort() != ("https".equalsIgnoreCase(scheme) ? 443 : 80))) {
            throw remoteFailure();
        }

        String host = withoutBrackets(uri.getHost());
        try {
            // Validate and pin the resolved addresses used by the HTTP client. Never follow redirects.
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (Arrays.stream(addresses).anyMatch(address -> !isPublic(address))) {
                throw remoteFailure();
            }
            var config = RequestConfig.custom().setConnectTimeout(4000).setSocketTimeout(4000)
                    .setConnectionRequestTimeout(4000).build();
            try (var client = HttpClients.custom().setDefaultRequestConfig(config).disableRedirectHandling()
                    .disableAutomaticRetries().disableCookieManagement().disableContentCompression()
                    .setDnsResolver(name -> {
                        if (!host.equalsIgnoreCase(withoutBrackets(name))) {
                            throw new UnknownHostException();
                        }
                        return addresses.clone();
                    }).build();
                 var response = client.execute(new HttpGet(uri))) {
                int status = response.getStatusLine().getStatusCode();
                var entity = response.getEntity();
                if (status < 200 || status >= 300 || entity == null) {
                    throw remoteFailure();
                }
                String path = uri.getPath();
                String filename = path.substring(path.lastIndexOf('/') + 1);
                var header = entity.getContentType();
                String mime = header == null ? "" : header.getValue().split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
                if (!isSupportedFilename(filename) && !mime.equals("text/plain") && !mime.equals("text/markdown")) {
                    throw new BusinessException(1502, "远程文件须为 Markdown 或 TXT 文本");
                }
                if (entity.getContentLength() > MAX_BYTES) {
                    throw new BusinessException(1502, "知识文档不能超过 10MB");
                }
                var input = entity.getContent();
                var body = new ByteArrayOutputStream();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (System.nanoTime() - deadline > 0) {
                        throw remoteFailure();
                    }
                    if (body.size() + count > MAX_BYTES) {
                        throw new BusinessException(1502, "知识文档不能超过 10MB");
                    }
                    body.write(buffer, 0, count);
                }
                String source = scheme + "://" + uri.getHost() + (path.isEmpty() ? "/" : path);
                return new Document(filename.isBlank() ? host : filename, source, body.toByteArray());
            }
        } catch (IOException | IllegalArgumentException e) {
            throw remoteFailure();
        }
    }

    public static boolean isSupportedFilename(String filename) {
        String name = filename == null ? "" : filename.toLowerCase(Locale.ROOT);
        return name.endsWith(".md") || name.endsWith(".txt") || name.endsWith(".markdown");
    }

    private static String withoutBrackets(String host) {
        return host.startsWith("[") ? host.substring(1, host.length() - 1) : host;
    }

    private static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] bytes = address.getAddress();
        int a = Byte.toUnsignedInt(bytes[0]);
        int b = Byte.toUnsignedInt(bytes[1]);
        int c = Byte.toUnsignedInt(bytes[2]);
        if (bytes.length == 4) {
            return a > 0 && a < 224 && !(a == 100 && b >= 64 && b <= 127)
                    && !(a == 192 && (b == 0 || (b == 88 && c == 99)))
                    && !(a == 198 && (b == 18 || b == 19 || (b == 51 && c == 100)))
                    && !(a == 203 && b == 0 && c == 113);
        }
        return (a & 0xe0) == 0x20 && !(a == 0x20 && b == 0x02)
                && !(a == 0x20 && b == 0x01 && (c < 2 || (c == 0x0d && Byte.toUnsignedInt(bytes[3]) == 0xb8)))
                && !(a == 0x3f && b == 0xff);
    }

    private static BusinessException remoteFailure() {
        return new BusinessException(1501, "远程文档抓取失败，请填写可访问的公开 HTTP(S) 文本地址");
    }
}
