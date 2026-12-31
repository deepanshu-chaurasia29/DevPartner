package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.repo.ConnectionRequestRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;
import java.util.Set;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;

/**
 * This service tells friends when a saved profile changes.
 * <p>Responsibility — Ask connected tabs to reload allowed details only after the edit is committed.
 */
@Service
@RequiredArgsConstructor
public class ProfileChanges {
    private final ConnectionRequestRepository connections;
    private final ApplicationEventPublisher events;
    private final PrivateMessages messages;

    public void notifyFriends(String owner) {
        var recipients = connections.findPartnerAccounts(owner, ACCEPTED);
        if (!recipients.isEmpty()) events.publishEvent(new Refresh(recipients));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void deliver(Refresh refresh) {
        var signal = Map.of("status", "PROFILE_CHANGED");
        for (String account : refresh.recipients()) {
            messages.sendToAccount(account, "/queue/connections", signal);
        }
    }

    /**
     * This internal event holds the recipients of one edit.
     * <p>Responsibility — Keep account IDs on the server while the transaction finishes.
     */
    record Refresh(Set<String> recipients) {}
}
