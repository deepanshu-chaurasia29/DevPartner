package dev.devpartner.dto;

import java.util.UUID;

/**
 * A search result identifies a developer who shares skills with the signed-in user.
 * <p>Responsibility — Show who matched, how many of the searcher's skills they share and whether they can connect.
 */
public record DeveloperMatch(UUID developerKey, String username, String name, String avatar, int sharedSkillCount,
                             int searchedSkillCount, double matchPercentage, String confidence, ConnectionState connectionState) {
    /**
     * This state tells search what it can offer for a matched developer.
     * <p>Responsibility — Offer a new invitation, review an incoming one or show the sender's status.
     */
    public enum ConnectionState {
        AVAILABLE, VIEW, INCOMING, REQUEST_SENT, CLOSED
    }

}
