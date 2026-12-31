package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.dto.Introduction;
import dev.devpartner.dto.ConnectionNotification;
import dev.devpartner.dto.IncomingConnectionRequest;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.DiscoveryFeedbackRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;
import static dev.devpartner.model.ConnectionRequest.Status.PENDING;
import static dev.devpartner.model.ConnectionRequest.Status.REJECTED;

/**
 * This service manages invitations and mutual connections between developers.
 * <p>Responsibility — Send invitations, enforce who can decide them and list accepted partners.
 */
@Service
@RequiredArgsConstructor
public class ConnectionRequestService {
    private final ProfileDao profiles;
    private final ConnectionRequestRepository requests;
    private final SkillPolicy skills;
    private final ApplicationEventPublisher events;
    private final FeedbackService feedback;
    private final DiscoveryFeedbackRepository preferences;

    @Transactional
    public void send(AccountIdentity identity, UUID recipientKey) {
        send(identity, recipientKey, null);
    }

    @Transactional
    public void send(AccountIdentity identity, UUID recipientKey, Introduction introduction) {
        if (recipientKey == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a developer to connect with.");
        }
        var participants = lockParticipants(identity, recipientKey);
        var sender = participants.current();
        var recipient = participants.other();
        if (preferences.blocked(sender.getPublicId(), recipientKey)) {
            throw ProfileAccess.hidden();
        }
        var reverse = requests.findBySender_AccountIdAndRecipient_AccountId(recipient.getAccountId(), sender.getAccountId());
        if (reverse.map(ConnectionRequest::getStatus).orElse(null) == ACCEPTED) {
            return;
        }
        if (reverse.map(ConnectionRequest::getStatus).orElse(null) == PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Review the invitation in Requests.");
        }
        var previous = requests.findBySender_AccountIdAndRecipient_AccountId(sender.getAccountId(), recipient.getAccountId());
        if (previous.isPresent()) {
            if (previous.get().getStatus() == REJECTED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This invitation is closed.");
            }
            if (previous.get().getStatus() == PENDING || previous.get().getStatus() == ACCEPTED) return;
        }
        if (!recipient.getPrivacy().visible(false)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "This developer is unavailable.");
        }
        String purpose = introduction == null ? null : IntroductionPolicy.validate(recipient, introduction);
        if (introduction != null && purpose == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This offer is no longer available.");
        }
        if (purpose == null && !skills.compareSorted(sender.matchingSkills(), recipient.matchingSkills()).canInvite()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This developer must match at least 60% of your skills.");
        }
        if (previous.isPresent()) previous.get().reopen(purpose);
        else requests.save(new ConnectionRequest(sender, recipient, purpose));
        notifyParticipants(sender, recipient, PENDING);
    }

    @Transactional(readOnly = true)
    public List<IncomingConnectionRequest> inbox(AccountIdentity identity) {
        return requests.findInbox(identity.accountId(), PENDING);
    }

    @Transactional(readOnly = true)
    public List<ConnectedDeveloper> connections(AccountIdentity identity) {
        return requests.findPartners(identity.accountId(), ACCEPTED);
    }

    @Transactional
    public void respond(AccountIdentity identity, UUID senderKey, Status decision) {
        var participants = lockParticipants(identity, senderKey);
        String recipientId = participants.current().getAccountId();
        String senderId = participants.other().getAccountId();
        var request = requests.findBySender_AccountIdAndRecipient_AccountId(senderId, recipientId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This invitation was not found."));
        if (request.getStatus() == decision) {
            return;
        }
        if (request.getStatus() != PENDING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This invitation already has a decision.");
        }

        if (preferences.blocked(participants.current().getPublicId(), senderKey)) throw ProfileAccess.hidden();
        request.resolve(decision);
        if (decision == ACCEPTED) {
            feedback.accepted(participants.current(), participants.other());
            feedback.accepted(participants.other(), participants.current());
        }
        // Older versions allowed two open invitations. Both must share the first decision.
        requests.findBySender_AccountIdAndRecipient_AccountId(recipientId, senderId)
                .filter(reverse -> reverse.getStatus() == PENDING)
                .ifPresent(reverse -> reverse.resolve(decision));
        notifyParticipants(participants.other(), participants.current(), decision);
    }

    @Transactional
    public void close(AccountIdentity identity, UUID otherKey, String action) {
        var pair = lockParticipants(identity, otherKey);
        var me = pair.current();
        var other = pair.other();
        var sent = requests.findBySender_AccountIdAndRecipient_AccountId(me.getAccountId(), other.getAccountId());
        var received = requests.findBySender_AccountIdAndRecipient_AccountId(other.getAccountId(), me.getAccountId());
        if ("withdraw".equals(action)) {
            var request = sent.orElseThrow(ProfileAccess::hidden);
            if (request.getStatus() == Status.WITHDRAWN) return;
            if (request.getStatus() != PENDING) throw new ResponseStatusException(HttpStatus.CONFLICT);
            request.resolve(Status.WITHDRAWN);
            notifyParticipants(me, other, Status.WITHDRAWN);
            return;
        }
        boolean block = "block".equals(action);
        if (!block && !"disconnect".equals(action)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var rows = java.util.stream.Stream.concat(sent.stream(), received.stream()).toList();
        if (rows.stream().noneMatch(row -> row.getStatus() == ACCEPTED || (block && row.getStatus() == PENDING))) {
            if (block ? preferences.blocked(me.getPublicId(), otherKey)
                    : rows.stream().anyMatch(row -> row.getStatus() == Status.DISCONNECTED)) return;
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        for (var row : rows) {
            if (row.getStatus() == ACCEPTED) row.disconnect();
            else if (row.getStatus() == PENDING) row.resolve(Status.WITHDRAWN);
        }
        if (block) feedback.blockContact(me, otherKey);
        // Both tabs refresh, without telling a peer whether a block was chosen.
        notifyParticipants(me, other, Status.DISCONNECTED);
        events.publishEvent(new ContactEnded(me.getAccountId(), other.getAccountId()));
    }

    /** Responsibility — End any voice session between these accounts once the change commits. */
    public record ContactEnded(String first, String second) {}

    private void notifyParticipants(Profile sender, Profile recipient, Status status) {
        events.publishEvent(new ConnectionUpdate(recipient.getAccountId(),
                new ConnectionNotification(status, true, sender.getDisplayName(), sender.getPublicId())));
        events.publishEvent(new ConnectionUpdate(sender.getAccountId(),
                new ConnectionNotification(status, false, recipient.getDisplayName(), recipient.getPublicId())));
    }

    /**
     * This event carries the delivery address separately from the browser notification.
     * <p>Responsibility — Give the controller the account to notify after the database commits.
     */
    public record ConnectionUpdate(String accountId, ConnectionNotification notification) {}

    private Participants lockParticipants(AccountIdentity identity, UUID otherKey) {
        var participants = profiles.lockForConnection(identity.accountId(), otherKey);
        var current = participants.stream().filter(p -> p.getAccountId().equals(identity.accountId())).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Create your profile first."));
        var other = participants.stream().filter(p -> p.getPublicId().equals(otherKey)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This developer could not be found."));
        if (!current.active() || !other.active()) throw ProfileAccess.hidden();
        if (current.getAccountId().equals(other.getAccountId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose another developer.");
        }
        return new Participants(current, other);
    }

    /**
     * These are the two profiles involved in a request.
     * <p>Responsibility — Keep the signed-in profile and the other profile locked during a change.
     */
    private record Participants(Profile current, Profile other) {}
}
