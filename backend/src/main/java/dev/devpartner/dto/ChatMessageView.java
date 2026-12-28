package dev.devpartner.dto;

import dev.devpartner.model.ChatMessage;

import java.time.Instant;
import java.util.UUID;

/**
 * This response represents a saved message in history or a live update.
 * <p>Responsibility — Give the chat panel text, public participant keys and the stable message ID.
 */
public record ChatMessageView(String id, UUID senderKey, UUID recipientKey, UUID clientMessageId,
                              String body, Instant createdAt) {
    public static ChatMessageView from(ChatMessage message) {
        return new ChatMessageView(message.getId().toString(), message.getSender().getPublicId(),
                message.getRecipient().getPublicId(), message.getClientMessageId(), message.getBody(),
                message.getCreatedAt());
    }
}
