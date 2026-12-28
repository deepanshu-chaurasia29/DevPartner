package dev.devpartner.dto;

import java.util.UUID;

/**
 * This response describes why a message could not be saved.
 * <p>Responsibility — Give the sending tab a safe error and identify the affected draft.
 */
public record ChatSendError(UUID clientMessageId, String message) {}
