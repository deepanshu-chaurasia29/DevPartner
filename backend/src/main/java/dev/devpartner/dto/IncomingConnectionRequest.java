package dev.devpartner.dto;

import java.util.UUID;

/**
 * This response represents one request in the recipient's inbox.
 * <p>Responsibility — Let the dashboard show who sent the pending request.
 */
public record IncomingConnectionRequest(UUID senderKey, String username, String name, String avatar, String introduction) {

}
