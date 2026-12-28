package dev.devpartner.dto;

import java.util.UUID;

/**
 * This request describes what a developer typed in an open chat.
 * <p>Responsibility — Carry the recipient, text and retry key to the server for validation.
 */
public record SendChatMessage(UUID recipientKey, UUID clientMessageId, String body) {}
