package dev.devpartner.model;

/**
 * This is the account that Google or GitHub verified during login.
 * <p>Responsibility — Combine the provider name and user ID so ProfileService can find the right
 * profile.
 */
public record AccountIdentity(String provider, String subject, String displayName, String username, String avatarUrl) {
    public String accountId() {
        return provider + ":" + subject;
    }
}
