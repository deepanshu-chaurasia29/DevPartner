package dev.devpartner.model;

/**
 * This is the account that Google or GitHub verified during login.
 * <p>Responsibility — Combine the provider name and user ID so ProfileService can find the right
 * profile.
 */
public record AccountIdentity(String provider, String subject, String displayName, String username, String avatarUrl,
                              String email, String ownerId) {
    public AccountIdentity(String provider, String subject, String displayName, String username, String avatarUrl) {
        this(provider, subject, displayName, username, avatarUrl, null, null);
    }

    public String loginKey() { return provider + ":" + subject; }

    public AccountIdentity forOwner(String account) {
        return new AccountIdentity(provider, subject, displayName, username, avatarUrl, email, account);
    }

    public String accountId() {
        return ownerId == null ? loginKey() : ownerId;
    }
}
