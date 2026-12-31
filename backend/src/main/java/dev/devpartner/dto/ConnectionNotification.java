package dev.devpartner.dto;

import dev.devpartner.model.ConnectionRequest.Status;
import java.util.UUID;

/**
 * This is a private update about a connection request.
 * <p>Responsibility — Tell one participant what changed, who the other developer is and who received the invite.
 */
public record ConnectionNotification(Status status, boolean incoming, String name, UUID developerKey) {}
