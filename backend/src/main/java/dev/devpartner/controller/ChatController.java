package dev.devpartner.controller;

import dev.devpartner.dto.ChatHistory;
import dev.devpartner.dto.ChatSendError;
import dev.devpartner.dto.SendChatMessage;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ChatService;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.UUID;

/**
 * The chat panel reads history over HTTP and sends messages over STOMP.
 * <p>Responsibility — Pass the signed-in identity to ChatService and deliver only committed messages.
 */
@RestController
public class ChatController {
    private final ChatService chat;
    private final OAuthIdentityMapper identities;
    private final SimpMessagingTemplate broker;

    public ChatController(ChatService chat, OAuthIdentityMapper identities, SimpMessagingTemplate broker) {
        this.chat = chat;
        this.identities = identities;
        this.broker = broker;
    }

    @GetMapping("/api/me/connections/{partnerKey}/messages")
    public ChatHistory history(OAuth2AuthenticationToken auth, @PathVariable UUID partnerKey,
                               @RequestParam(required = false) Long before) {
        return chat.history(identities.from(auth).accountId(), partnerKey, before);
    }

    @SubscribeMapping("/chat.ready")
    public String ready() {
        return "ready";
    }

    @MessageMapping("/chat.send")
    @SendToUser(destinations = "/queue/chat-errors", broadcast = false)
    public ChatSendError send(Principal user, SendChatMessage input) {
        ChatService.SavedSend sent;
        try {
            sent = chat.send(user.getName(), input);
        } catch (ResponseStatusException error) {
            return new ChatSendError(input.clientMessageId(), error.getReason());
        }
        if (sent.created()) {
            broker.convertAndSendToUser(sent.recipientAccountId(), "/queue/chat", sent.message());
        }
        broker.convertAndSendToUser(user.getName(), "/queue/chat", sent.message());
        return null;
    }

    @MessageExceptionHandler(MessageConversionException.class)
    @SendToUser(destinations = "/queue/chat-errors", broadcast = false)
    public ChatSendError invalidPayload() {
        return new ChatSendError(null, "Could not read this chat message.");
    }
}
