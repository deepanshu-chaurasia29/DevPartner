package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An entity is a Java object that represents a database row.
 * <p>Responsibility — Keep one user's account details and ordered skills together so Hibernate can
 * store them in the profiles table. Give discovery a public reference for connection requests.
 */
@Entity
@Table(name = "profiles", indexes = @Index(name = "profiles_public_id_uidx", columnList = "public_id", unique = true))
public class Profile {
    @Id
    @Column(name = "account_id", length = 300, updatable = false)
    private String accountId;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(nullable = false, length = 16, updatable = false)
    private String provider;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    private String username;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "skills", length = 40, nullable = false)
    private String[] skills = new String[0];

    protected Profile() {
        // Required by JPA.
    }

    public Profile(AccountIdentity identity) {
        accountId = identity.accountId();
        publicId = UUID.randomUUID();
        provider = identity.provider();
        refreshIdentity(identity);
    }

    public void refreshIdentity(AccountIdentity identity) {
        if (!accountId.equals(identity.accountId())) {
            throw new IllegalArgumentException("Profile owner mismatch");
        }
        displayName = identity.displayName();
        username = identity.username();
        avatarUrl = identity.avatarUrl();
    }

    public void replaceSkills(List<String> values) {
        skills = values.toArray(String[]::new);
    }

    public String getAccountId() { return accountId; }
    public UUID getPublicId() { return publicId; }
    public String getDisplayName() { return displayName; }
    public String getUsername() { return username; }
    public String getAvatarUrl() { return avatarUrl; }
    public String getProvider() { return provider; }
    public List<String> getSkills() { return List.of(skills); }
}
