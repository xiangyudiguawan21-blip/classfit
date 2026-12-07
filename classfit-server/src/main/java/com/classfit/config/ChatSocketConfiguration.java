package com.classfit.config;

import com.classfit.extension.ai.*;
import com.classfit.extension.ai.ChatSocketEndpoint.Handshake;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Validator;
import jakarta.websocket.DeploymentException;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerContainer;
import jakarta.websocket.server.ServerEndpointConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.boot.web.servlet.ServletListenerRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration(proxyBeanMethods = false)
public class ChatSocketConfiguration {
    private final ThreadLocal<Handshake> authorizedUpgrade = new ThreadLocal<>();

    @Bean
    FilterRegistrationBean<Filter> chatSocketUpgradeFilter(ChatSocketAuth auth, ChatStore store,
            @Value("${classfit.ai.chat.ws-origins:https://servicewechat.com}") String configuredOrigins) {
        Set<String> origins = Arrays.stream(configuredOrigins.split(",")).map(String::strip).collect(Collectors.toSet());
        Filter filter = (request, response, chain) -> {
            var http = (HttpServletRequest) request;
            var reply = (HttpServletResponse) response;
            if (!"websocket".equalsIgnoreCase(http.getHeader("Upgrade"))) {
                reply.sendError(426);
                return;
            }
            String origin = http.getHeader("Origin");
            String port = http.getServerPort() == 80 && !http.isSecure() || http.getServerPort() == 443 && http.isSecure()
                    ? "" : ":" + http.getServerPort();
            String sameOrigin = http.getScheme() + "://" + http.getServerName() + port;
            if (origin != null && !origins.contains(origin) && !sameOrigin.equals(origin)) {
                reply.sendError(403);
                return;
            }
            var login = auth.authenticate(http.getHeader("Authorization"));
            String sessionId = http.getParameter("sessionId");
            Handshake handshake;
            try {
                if (login == null || !store.consumeTicket(login.userId(), login.jti(), http.getParameter("ticket"))) {
                    reply.sendError(401);
                    return;
                }
                if (sessionId != null) {
                    if (!sessionId.matches("[A-Za-z0-9_-]{1,64}")) {
                        reply.sendError(401);
                        return;
                    }
                    store.checkOwner(login.userId(), sessionId);
                }
                handshake = new Handshake(login, sessionId);
            } catch (RuntimeException e) {
                reply.sendError(401);
                return;
            }
            authorizedUpgrade.set(handshake);
            try {
                chain.doFilter(request, response);
            } finally {
                authorizedUpgrade.remove();
            }
        };
        var registration = new FilterRegistrationBean<>(filter);
        registration.addUrlPatterns("/ws/chat");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }

    @Bean
    ServletListenerRegistrationBean<ServletContextListener> chatSocketEndpoint(ChatSocketAuth auth, ChatStore store,
            ChatService chat, ChatWorkers workers, ObjectMapper json, Validator validator) {
        return new ServletListenerRegistrationBean<>(new ServletContextListener() {
            @Override
            public void contextInitialized(ServletContextEvent event) {
                var container = (ServerContainer) event.getServletContext().getAttribute(ServerContainer.class.getName());
                if (container == null) {
                    throw new IllegalStateException("WebSocket 容器未启动");
                }
                var endpoint = ServerEndpointConfig.Builder.create(ChatSocketEndpoint.class, "/ws/chat")
                        .configurator(new ServerEndpointConfig.Configurator() {
                            @Override
                            public void modifyHandshake(ServerEndpointConfig config, HandshakeRequest request,
                                                        HandshakeResponse response) {
                                Handshake value = authorizedUpgrade.get();
                                if (value != null) {
                                    config.getUserProperties().put(ChatSocketEndpoint.HANDSHAKE, value);
                                }
                            }

                            @Override
                            public <T> T getEndpointInstance(Class<T> clazz) {
                                return clazz.cast(new ChatSocketEndpoint(auth, store, chat, workers, json, validator));
                            }
                        }).build();
                try {
                    container.addEndpoint(endpoint);
                } catch (DeploymentException e) {
                    throw new IllegalStateException("无法注册 AI WebSocket 通道", e);
                }
            }
        });
    }
}
