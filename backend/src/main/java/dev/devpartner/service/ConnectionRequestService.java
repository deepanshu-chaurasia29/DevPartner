package dev.devpartner.service;

import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.dto.IncomingConnectionRequest;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ConnectionRequestRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;
import static dev.devpartner.model.ConnectionRequest.Status.PENDING;
import static dev.devpartner.model.ConnectionRequest.Status.REJECTED;
import static dev.devpartner.service.SkillPolicy.MIN_SHARED_SKILLS;

/**
 * This service manages invitations and mutual connections between developers.
 * <p>Responsibility — Send invitations, enforce who can decide them and list accepted partners.
 */
@Service
public class ConnectionRequestService {
    private final ProfileDao profiles;
    private final ConnectionRequestRepository requests;
    private final SkillPolicy skills;

    public ConnectionRequestService(ProfileDao profiles, ConnectionRequestRepository requests, SkillPolicy skills) {
        this.profiles = profiles;
        this.requests = requests;
        this.skills = skills;
    }

    @Transactional
    public void send(AccountIdentity identity, UUID recipientKey) {
        if (recipientKey == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a developer to connect with.");
        }
        var participants = lockParticipants(identity, recipientKey);
        var sender = participants.current();
        var recipient = participants.other();
        var reverse = requests.findBySender_AccountIdAndRecipient_AccountId(recipient.getAccountId(), sender.getAccountId());
        if (reverse.map(ConnectionRequest::getStatus).orElse(null) == ACCEPTED) {
            return;
        }
        var previous = requests.findBySender_AccountIdAndRecipient_AccountId(sender.getAccountId(), recipient.getAccountId());
        if (previous.isPresent()) {
            if (previous.get().getStatus() == REJECTED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This invitation is closed.");
            }
            return;
        }
        if (skills.sharedCount(skills.matchKeys(sender.getSkills()), recipient.getSkills()) < MIN_SHARED_SKILLS) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You need at least five shared skills to connect.");
        }
        requests.save(new ConnectionRequest(sender, recipient));
    }

    @Transactional(readOnly = true)
    public List<IncomingConnectionRequest> inbox(AccountIdentity identity) {
        return requests.findAllByRecipient_AccountIdAndStatusOrderByCreatedAtDescIdDesc(identity.accountId(), PENDING).stream()
                .map(ConnectionRequest::getSender)
                .map(sender -> new IncomingConnectionRequest(sender.getPublicId(), sender.getUsername(), sender.getDisplayName()))
                .toList();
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

        request.resolve(decision);
        if (decision == ACCEPTED) {
            requests.findBySender_AccountIdAndRecipient_AccountId(recipientId, senderId)
                    .filter(reverse -> reverse.getStatus() == PENDING)
                    .ifPresent(reverse -> reverse.resolve(ACCEPTED));
        }
    }

    private Participants lockParticipants(AccountIdentity identity, UUID otherKey) {
        var participants = profiles.lockForConnection(identity.accountId(), otherKey);
        var current = participants.stream().filter(p -> p.getAccountId().equals(identity.accountId())).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Create your profile first."));
        var other = participants.stream().filter(p -> p.getPublicId().equals(otherKey)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This developer could not be found."));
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
