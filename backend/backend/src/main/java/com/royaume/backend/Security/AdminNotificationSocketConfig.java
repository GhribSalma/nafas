package com.royaume.backend.Security;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import java.util.List;

@Configuration
@EnableWebSocket
public class AdminNotificationSocketConfig implements WebSocketConfigurer {
    private final AdminNotificationSocket socket;

    public AdminNotificationSocketConfig(AdminNotificationSocket socket) {
        this.socket = socket;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(socket, "/api/admin/notifications/socket")
                .addInterceptors(new HttpSessionHandshakeInterceptor(List.of()));
    }
}
