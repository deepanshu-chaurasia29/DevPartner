package dev.devpartner.config;

import dev.devpartner.security.ChatSocketSessions;
import dev.devpartner.security.OAuthIdentityMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.server.support.DefaultHandshakeHandler;

import java.security.Principal;
import java.util.Map;

/**
 * This configuration connects browser WebSockets to Spring's STOMP channels.
 * <p>Responsibility — Require the app origin, use the existing login and route messages to private queues.
 */
@Configuration
@EnableWebSocketMessageBroker
public class ChatWebSocketConfig implements WebSocketMessageBrokerConfigurer {
    private final String origin;
    private final OAuthIdentityMapper identities;
    private final ChatSocketSessions sessions;
    private final TaskScheduler scheduler;

    public ChatWebSocketConfig(@Value("${app.origin}") String origin, OAuthIdentityMapper identities,
                               ChatSocketSessions sessions, @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler scheduler) {
        this.origin = origin;
        this.identities = identities;
        this.sessions = sessions;
        this.scheduler = scheduler;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.setPreserveReceiveOrder(true);
        registry.addEndpoint("/ws/chat")
                .setAllowedOrigins(origin)
                .addInterceptors(sessions)
                .setHandshakeHandler(new DefaultHandshakeHandler() {
                    @Override
                    protected Principal determineUser(ServerHttpRequest request, WebSocketHandler handler,
                                                      Map<String, Object> attributes) {
                        if (request.getPrincipal() instanceof OAuth2AuthenticationToken login) {
                            String accountId = identities.from(login).accountId();
                            return UsernamePasswordAuthenticationToken.authenticated(accountId, null, login.getAuthorities());
                        }
                        return null;
                    }
                });
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.setApplicationDestinationPrefixes("/app");
        registry.setPreservePublishOrder(true);
        registry.enableSimpleBroker("/queue")
                .setTaskScheduler(scheduler)
                .setHeartbeatValue(new long[]{10_000, 10_000});
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registry) {
        registry.setMessageSizeLimit(16 * 1024)
                .setSendBufferSizeLimit(128 * 1024)
                .setSendTimeLimit(10_000)
                .setTimeToFirstMessage(10_000)
                .addDecoratorFactory(sessions::decorate);
    }
}
