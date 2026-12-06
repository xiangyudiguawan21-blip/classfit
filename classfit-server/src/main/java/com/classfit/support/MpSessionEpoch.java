package com.classfit.support;

import com.classfit.entity.User;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MpSessionEpoch {
    public static final String CLAIM = "mpSessionEpoch";
    private final ObjectMapper json;

    public long current(User user) {
        return read(user).path(CLAIM).asLong(0);
    }

    public boolean matches(User user, Claims claims) {
        Number sessionEpoch = claims.get(CLAIM, Number.class);
        return current(user) == (sessionEpoch == null ? 0 : sessionEpoch.longValue());
    }

    public String revoke(User user) {
        JsonNode metadata = read(user);
        ObjectNode properties;
        if (metadata instanceof ObjectNode object) {
            properties = object;
        } else {
            properties = json.createObjectNode();
            properties.set("legacy", metadata);
        }
        properties.put(CLAIM, metadata.path(CLAIM).asLong(0) + 1);
        return properties.toString();
    }

    private JsonNode read(User user) {
        if (user.getExtJson() == null || user.getExtJson().isBlank()) {
            return json.createObjectNode();
        }
        try {
            return json.readTree(user.getExtJson());
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("账号扩展字段格式错误", ex);
        }
    }
}
