package dev.devpartner.model;

import jakarta.persistence.*;
import java.util.UUID;
import org.springframework.data.domain.Persistable;

/**
 * A private record keeps one person's choices about another person.
 * <p>Responsibility — Save reversible preferences and optional interaction counts without storing search text.
 */
@Entity
@Table(name="discovery_feedback", uniqueConstraints=@UniqueConstraint(columnNames={"viewer","subject"}))
public class DiscoveryFeedback implements Persistable<String> {
    @Id @Column(name="pair_key",length=73)
    private String pairKey;
    private UUID viewer;
    private UUID subject;
    private boolean saved, hidden, blocked, collaborated, accepted;
    private int preference, impressions, visits;

    // Pair keys are assigned in Java. Tell Spring which rows are new to avoid a lookup per impression.
    @Transient
    private boolean newEntry = true;

    @Override public String getId() { return pairKey; }
    @Override public boolean isNew() { return newEntry; }

    @PostLoad @PostPersist
    private void markStored() { newEntry = false; }

    protected DiscoveryFeedback() {}
    public DiscoveryFeedback(UUID viewer, UUID subject) {
        this.viewer = viewer;
        this.subject = subject;
        pairKey = viewer + ":" + subject;
    }

    public void apply(String action) {
        switch (action) {
            case "SAVE" -> saved = true;
            case "UNSAVE" -> saved = false;
            case "RELEVANT" -> preference = 1;
            case "PASS" -> preference = -1;
            case "RESET" -> preference = 0;
            case "HIDE" -> hidden = true;
            case "BLOCK" -> blocked = true;
            case "RESTORE" -> { hidden = false; blocked = false; if (preference < 0) preference = 0; }
            case "VISIT" -> visits++;
            case "IMPRESSION" -> impressions++;
            case "ACCEPT" -> accepted = true;
            case "WORKED" -> collaborated = true;
            case "UNDO_WORKED" -> collaborated = false;
            default -> throw new IllegalArgumentException("Unknown action");
        }
    }
    public UUID getSubject() { return subject; }
    public boolean isSaved() { return saved; }
    public boolean isCollaborated() { return collaborated; }
    public int getPreference() { return preference; }
}
