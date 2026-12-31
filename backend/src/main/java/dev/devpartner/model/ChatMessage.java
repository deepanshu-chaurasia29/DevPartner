package dev.devpartner.model;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.UUID;

/**
 * A chat message is one saved entry in a conversation between two connected developers.
 * <p>Responsibility — Keep its participants, text, time and retry key together in PostgreSQL.
 */
@Entity
@Table(name = "chat_messages",
        check = @CheckConstraint(name = "chat_messages_distinct_accounts", constraint = "sender_id <> recipient_id"),
        indexes = {
                @Index(name = "chat_messages_sender_client_uidx", columnList = "sender_id, client_message_id", unique = true),
                @Index(name = "chat_messages_pair_idx", columnList = "sender_id, recipient_id, id DESC")
        })
public class ChatMessage {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sender_id", nullable = false, updatable = false)
    private Profile sender;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false, updatable = false)
    private Profile recipient;

    @Column(name = "client_message_id", nullable = false, updatable = false)
    private UUID clientMessageId;

    @Column(nullable = false, updatable = false, length = 2000)
    private String body;

    @Column(nullable = false)
    private boolean unread = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ChatMessage() {}

    public ChatMessage(Profile sender, Profile recipient, UUID clientMessageId, String body) {
        this.sender = sender;
        this.recipient = recipient;
        this.clientMessageId = clientMessageId;
        this.body = body;
    }

    public Long getId() { return id; }
    public Profile getSender() { return sender; }
    public Profile getRecipient() { return recipient; }
    public UUID getClientMessageId() { return clientMessageId; }
    public String getBody() { return body; }
    public Instant getCreatedAt() { return createdAt; }
}
