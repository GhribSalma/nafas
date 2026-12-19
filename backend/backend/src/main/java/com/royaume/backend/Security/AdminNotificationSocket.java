package com.royaume.backend.Security;

import com.royaume.backend.Service.AdminNotificationService.Changed;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.TextWebSocketHandler;
import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class AdminNotificationSocket extends TextWebSocketHandler {
    private final Map<String, WebSocketSession> sockets = new ConcurrentHashMap<>();
    private final SessionRegistry registry;

    public AdminNotificationSocket(SessionRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws IOException {
        session.setTextMessageSizeLimit(256);
        if (!authorized(session)) {
            session.close(CloseStatus.POLICY_VIOLATION);
            return;
        }
        sockets.put(session.getId(), new ConcurrentWebSocketSessionDecorator(session, 1000, 4096));
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sockets.remove(session.getId());
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        disconnect(session, CloseStatus.SERVER_ERROR);
    }

    @TransactionalEventListener
    public void refresh(Changed event) {
        for (var session : sockets.values()) {
            if (!authorized(session)) {
                disconnect(session, CloseStatus.POLICY_VIOLATION);
                continue;
            }
            try {
                session.sendMessage(new TextMessage("refresh"));
            } catch (IOException | IllegalStateException exception) {
                disconnect(session, CloseStatus.SERVER_ERROR);
            }
        }
    }

    private boolean authorized(WebSocketSession session) {
        var httpId = session.getAttributes().get(HttpSessionHandshakeInterceptor.HTTP_SESSION_ID_ATTR_NAME);
        if (!(httpId instanceof String id) || session.getPrincipal() == null) return false;
        var info = registry.getSessionInformation(id);
        return info != null && !info.isExpired();
    }

    private void disconnect(WebSocketSession session, CloseStatus status) {
        sockets.remove(session.getId());
        try {
            session.close(status);
        } catch (IOException ignored) {
            // The connection is already unusable.
        }
    }
}
