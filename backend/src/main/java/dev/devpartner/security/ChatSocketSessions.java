package dev.devpartner.security;

import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionIdListener;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.WebUtils;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A chat socket belongs to the HTTP session used during its handshake.
 * <p>Responsibility — Close the session's sockets when it expires, signs out or changes login.
 */
@Component
public class ChatSocketSessions implements HandshakeInterceptor, HttpSessionIdListener {
    private static final String SESSION_KEY = ChatSocketSessions.class.getName();

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler handler, Map<String, Object> attributes) {
        if (!(request instanceof ServletServerHttpRequest servlet)) return false;
        var session = servlet.getServletRequest().getSession(false);
        if (session == null) return false;

        synchronized (WebUtils.getSessionMutex(session)) {
            try {
                var sockets = (SessionSockets) session.getAttribute(SESSION_KEY);
                if (sockets == null) {
                    sockets = new SessionSockets();
                    session.setAttribute(SESSION_KEY, sockets);
                }
                attributes.put(SESSION_KEY, sockets);
            } catch (IllegalStateException expired) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler handler, Exception error) {}

    @Override
    public void sessionIdChanged(HttpSessionEvent event, String oldSessionId) {
        event.getSession().removeAttribute(SESSION_KEY);
    }

    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                var sockets = (SessionSockets) session.getAttributes().get(SESSION_KEY);
                if (sockets == null || !sockets.add(session)) {
                    session.close(CloseStatus.POLICY_VIOLATION);
                    return;
                }
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                var sockets = (SessionSockets) session.getAttributes().get(SESSION_KEY);
                if (sockets != null) sockets.remove(session);
                super.afterConnectionClosed(session, status);
            }
        };
    }

    /**
     * This attribute tracks the sockets opened by one signed-in session.
     * <p>Responsibility — Close registered sockets when the servlet container removes the attribute.
     */
    private static class SessionSockets implements HttpSessionBindingListener {
        private final Set<WebSocketSession> open = new HashSet<>();
        private boolean closed;

        synchronized boolean add(WebSocketSession session) {
            return !closed && open.add(session);
        }

        synchronized void remove(WebSocketSession session) {
            open.remove(session);
        }

        @Override
        public void valueUnbound(HttpSessionBindingEvent event) {
            List<WebSocketSession> sessions;
            synchronized (this) {
                closed = true;
                sessions = List.copyOf(open);
                open.clear();
            }
            for (var session : sessions) {
                try {
                    session.close(CloseStatus.POLICY_VIOLATION);
                } catch (IOException ignored) {
                    // The client may have already closed its transport.
                }
            }
        }
    }
}
