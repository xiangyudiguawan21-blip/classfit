package com.classfit.extension.ai;

import com.classfit.exception.BusinessException;
import com.classfit.extension.ai.ChatProtocol.Event;
import com.classfit.extension.ai.ChatProtocol.Location;
import com.classfit.extension.ai.ChatProtocol.Request;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import jakarta.websocket.*;
import lombok.RequiredArgsConstructor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

@RequiredArgsConstructor
public class ChatSocketEndpoint extends Endpoint {
    public static final String HANDSHAKE = "classfit.chat.handshake";
    public record Handshake(ChatSocketAuth.Login login, String sessionId) {}
    private final ChatSocketAuth authentication;
    private final ChatStore store;
    private final ChatService chat;
    private final ChatWorkers workers;
    private final ObjectMapper json;
    private final Validator validator;

    @Override
    public void onOpen(Session socket, EndpointConfig configuration) {
        Object property = configuration.getUserProperties().get(HANDSHAKE);
        if (!(property instanceof Handshake handshake)) {
            close(socket, CloseReason.CloseCodes.VIOLATED_POLICY, "Unauthorized");
            return;
        }
        socket.setMaxTextMessageBufferSize(16000);
        socket.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 5000L);
        var activeSession = new AtomicReference<>(handshake.sessionId);
        var lastPing = new AtomicLong(System.nanoTime());
        var busy = new AtomicBoolean();
        var timer = workers.heartbeat(() -> {
            if (System.nanoTime() - lastPing.get() >= Duration.ofSeconds(30).toNanos()) {
                close(socket, CloseReason.CloseCodes.GOING_AWAY, "Heartbeat timeout");
            }
        });
        socket.getUserProperties().put("timer", timer);
        socket.addMessageHandler(String.class, text -> {
            String requestId = null;
            try {
                var frame = json.readTree(text);
                String type = frame.path("type").asText();
                if ("ping".equals(type)) {
                    lastPing.set(System.nanoTime());
                    send(socket, null, new Event("pong", Map.of()));
                    return;
                }
                requestId = frame.path("requestId").asText(null);
                if (requestId != null && requestId.length() > 100) {
                    error(socket, null, 1003, "requestId 长度无效");
                    return;
                }
                if (!"chat".equals(type)) {
                    error(socket, requestId, 1003, "不支持的 WebSocket 消息类型");
                    return;
                }
                String sessionId = frame.path("sessionId").asText(null);
                var request = new Request(frame.path("message").asText(null),
                        sessionId == null ? activeSession.get() : sessionId, frame.path("scene").asText(null),
                        frame.hasNonNull("location") ? json.treeToValue(frame.get("location"), Location.class) : null, true);
                if (!validator.validate(request).isEmpty()) {
                    error(socket, requestId, 1003, "对话参数无效，消息长度需在 1~2000 字符之间");
                    return;
                }
                if (!busy.compareAndSet(false, true)) {
                    error(socket, requestId, 1208, "该会话正在生成回复，请稍后重试");
                    return;
                }
                String trace = requestId;
                try {
                    workers.submit(() -> {
                        try {
                            if (!authentication.active(handshake.login)) {
                                error(socket, trace, 1001, "登录已过期");
                                close(socket, CloseReason.CloseCodes.VIOLATED_POLICY, "Unauthorized");
                                return;
                            }
                            var turn = store.start(handshake.login.userId(), request.sessionId());
                            var reply = chat.run(handshake.login.userId(), request, turn, event -> send(socket, trace, event));
                            activeSession.set(reply.sessionId());
                        } catch (BusinessException e) {
                            error(socket, trace, e.getCode(), e.getMessage());
                        } catch (RuntimeException e) {
                            error(socket, trace, 1501, "对话暂不可用");
                        } finally {
                            busy.set(false);
                        }
                    });
                } catch (RejectedExecutionException e) {
                    busy.set(false);
                    error(socket, trace, 1208, "系统繁忙，请稍后重试");
                }
            } catch (IOException | RuntimeException e) {
                error(socket, requestId, 1003, "消息格式无效");
            }
        });
    }

    @Override
    public void onClose(Session session, CloseReason reason) {
        cancelTimer(session);
    }

    @Override
    public void onError(Session session, Throwable failure) {
        cancelTimer(session);
        if (session != null) {
            close(session, CloseReason.CloseCodes.UNEXPECTED_CONDITION, "Connection error");
        }
    }

    private void send(Session socket, String requestId, Event event) {
        if (!socket.isOpen()) {
            return;
        }
        var body = new LinkedHashMap<String,Object>();
        body.put("type", event.type());
        if (requestId != null) {
            body.put("requestId", requestId);
        }
        body.put("data", event.data());
        try {
            synchronized (socket) {
                if (socket.isOpen()) {
                    socket.getBasicRemote().sendText(json.writeValueAsString(body));
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void error(Session socket, String requestId, int code, String message) {
        try {
            send(socket, requestId, new Event("error", Map.of("code", code, "message", message, "recoverable", code != 1002)));
        } catch (RuntimeException ignored) {
            close(socket, CloseReason.CloseCodes.GOING_AWAY, "Disconnected");
        }
    }

    private static void cancelTimer(Session session) {
        if (session != null && session.getUserProperties().remove("timer") instanceof java.util.concurrent.Future<?> timer) {
            timer.cancel(false);
        }
    }

    private static void close(Session socket, CloseReason.CloseCode code, String reason) {
        try {
            socket.close(new CloseReason(code, reason));
        } catch (IOException ignored) {
            // Connection is already closing.
        }
    }
}
