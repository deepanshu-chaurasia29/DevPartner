package dev.devpartner.dto;

import java.util.UUID;

/**
 * A search result identifies a developer who shares skills with the signed-in user.
 * <p>Responsibility — Give the dashboard the developer's name, shared skill count and request state.
 */
public record DeveloperMatch(UUID developerKey, String username, String name, int sharedSkillCount,
                             ConnectionState connectionState) {
    /**
     * This state tells search what it can offer for a matched developer.
     * <p>Responsibility — Show the Connect button or the state of an outgoing request.
     */
    public enum ConnectionState {
        AVAILABLE, REQUEST_SENT, CLOSED
    }

}
