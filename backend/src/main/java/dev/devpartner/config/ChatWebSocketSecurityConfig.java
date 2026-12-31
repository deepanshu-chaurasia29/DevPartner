package dev.devpartner.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.socket.EnableWebSocketSecurity;
import org.springframework.security.messaging.access.intercept.MessageMatcherDelegatingAuthorizationManager;

/**
 * Spring Security authorizes inbound STOMP frames and checks the CSRF token on CONNECT.
 * <p>Responsibility — Allow signed-in users to send chat and call signals and listen to their own queues.
 */
@Configuration
@EnableWebSocketSecurity
public class ChatWebSocketSecurityConfig {
    @Bean
    AuthorizationManager<Message<?>> chatAuthorization(MessageMatcherDelegatingAuthorizationManager.Builder messages) {
        return messages
                .simpTypeMatchers(SimpMessageType.CONNECT, SimpMessageType.DISCONNECT,
                        SimpMessageType.UNSUBSCRIBE, SimpMessageType.HEARTBEAT).authenticated()
                .simpSubscribeDestMatchers("/user/queue/chat", "/user/queue/chat-errors", "/app/chat.ready",
                        "/user/queue/connections", "/app/connections.ready",
                        "/user/queue/voice", "/app/voice.ready").authenticated()
                .simpMessageDestMatchers("/app/chat.send", "/app/voice.signal").authenticated()
                .anyMessage().denyAll()
                .build();
    }
}
