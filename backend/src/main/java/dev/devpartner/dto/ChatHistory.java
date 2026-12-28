package dev.devpartner.dto;

import java.util.List;

/**
 * This response holds a page of saved conversation history.
 * <p>Responsibility — Show messages oldest first and give the panel a cursor for earlier messages.
 */
public record ChatHistory(List<ChatMessageView> messages, String before) {}
