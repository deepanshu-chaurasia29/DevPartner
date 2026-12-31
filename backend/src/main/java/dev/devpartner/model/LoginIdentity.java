package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Each row represents a verified provider login.
 * <p>Responsibility — Associate one stable Google or GitHub ID with one internal owner, independent of email.
 */
@Entity
@Table(name = "login_identities", uniqueConstraints = @UniqueConstraint(columnNames = {"owner_id","provider"}))
public class LoginIdentity {
    @Id @Column(name = "login_key", length = 300)
    private String loginKey;
    @Column(name = "owner_id", nullable = false, length = 300)
    private String ownerId;
    @Column(nullable = false, length = 16)
    private String provider;

    protected LoginIdentity() {}
    public LoginIdentity(AccountIdentity login, String ownerId) {
        this.loginKey = login.loginKey();
        this.provider = login.provider();
        this.ownerId = ownerId;
    }
    public String getLoginKey() { return loginKey; }
    public String getOwnerId() { return ownerId; }
    public String getProvider() { return provider; }
}
