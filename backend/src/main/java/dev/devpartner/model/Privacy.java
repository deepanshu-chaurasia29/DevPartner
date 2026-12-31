package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * These settings live on the profile row.
 * <p>Responsibility — Decide what a signed-in visitor or an accepted connection can see and do.
 */
@Embeddable
public record Privacy(@Column(name = "profile_visibility", length = 16) String visibility,
                      @Column(name = "resume_visibility", length = 16) String resume,
                      @Column(name = "cgpa_visibility", length = 16) String cgpa,
                      @Column(name = "contact_visibility", length = 16) String contact,
                      @Column(name = "message_access", length = 16) String messages,
                      @Column(name = "call_access", length = 16) String calls,
                      @Column(name = "online_visibility", length = 16) String online,
                      @Column(name = "seen_visibility", length = 16) String lastSeen) {
    public static Privacy defaults() {
        return new Privacy("members", "private", "private", "private", "connections", "connections", "private", "private");
    }

    public boolean permits(String audience, boolean connected) {
        return "members".equals(audience) || (connected && "connections".equals(audience));
    }

    public boolean visible(boolean connected) { return permits(visibility, connected); }
    public boolean allowsMessages() { return "connections".equals(messages); }
    public boolean allowsCalls() { return "connections".equals(calls); }
}
