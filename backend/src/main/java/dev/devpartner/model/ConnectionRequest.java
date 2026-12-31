package dev.devpartner.model;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * A connection request records an invitation and the recipient's decision.
 * <p>Responsibility — Keep the original participants and track whether their invitation is pending,
 * accepted, closed or withdrawn without deleting earlier messages.
 */
@Entity
@Table(name = "connection_requests",
        check = @CheckConstraint(name = "connection_requests_distinct_accounts", constraint = "sender_id <> recipient_id"),
        indexes = {
        @Index(name = "connection_requests_sender_recipient_uidx", columnList = "sender_id, recipient_id", unique = true),
        @Index(name = "connection_requests_inbox_idx", columnList = "recipient_id, created_at DESC, id DESC")
})
public class ConnectionRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false, updatable = false)
    private Profile sender;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false, updatable = false)
    private Profile recipient;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status = Status.PENDING;

    @Column(length = 160)
    private String introduction;

    protected ConnectionRequest() {}

    public ConnectionRequest(Profile sender, Profile recipient) {
        this(sender, recipient, null);
    }

    public ConnectionRequest(Profile sender, Profile recipient, String introduction) {
        this.introduction = introduction;
        this.sender = sender;
        this.recipient = recipient;
    }

    public void reopen(String purpose) {
        if (status != Status.WITHDRAWN && status != Status.DISCONNECTED) {
            throw new IllegalStateException("This invitation cannot be reopened.");
        }
        status = Status.PENDING;
        createdAt = Instant.now();
        introduction = purpose;
    }

    public void disconnect() {
        if (status != Status.ACCEPTED) throw new IllegalStateException("No active connection.");
        status = Status.DISCONNECTED;
    }

    public Profile getSender() {
        return sender;
    }

    public Status getStatus() {
        return status;
    }

    public void resolve(Status decision) {
        if (status != Status.PENDING || decision == Status.PENDING) {
            throw new IllegalStateException("Only pending requests can be resolved.");
        }
        status = decision;
    }

    /**
     * An invitation starts pending and ends with a decision from its recipient.
     * <p>Responsibility — Provide the states used by the inbox, search and mutual connections list.
     */
    public enum Status {
        PENDING, ACCEPTED, REJECTED, WITHDRAWN, DISCONNECTED
    }
}
