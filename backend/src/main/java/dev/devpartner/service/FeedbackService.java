package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.model.*;
import dev.devpartner.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import java.util.*;

/**
 * This service handles recommendation feedback.
 * <p>Responsibility — Limit personal preferences to their owner and collect optional events only with consent.
 */
@Service
@RequiredArgsConstructor
public class FeedbackService {
    private static final Set<String> CHOICES = Set.of("SAVE","UNSAVE","HIDE","BLOCK","RELEVANT","PASS","RESET",
            "RESTORE","IMPRESSION","VISIT","WORKED","UNDO_WORKED");
    private final ProfileRepository profiles;
    private final ConnectionRequestRepository requests;
    private final DiscoveryFeedbackRepository feedback;

    private boolean consent(Profile profile) {
        return profile.allowsDiscoveryMetrics();
    }

    @Transactional(readOnly=true)
    public boolean worked(String account, UUID key) {
        var owner = profiles.findById(account).filter(Profile::active).orElseThrow(ProfileAccess::hidden);
        return feedback.findByViewerAndSubject(owner.getPublicId(),key).map(DiscoveryFeedback::isCollaborated).orElse(false);
    }

    @Transactional
    public void impressions(String account, List<UUID> ids) {
        if (ids == null || ids.isEmpty() || ids.size() > DiscoveryService.PAGE || ids.stream().anyMatch(Objects::isNull)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        // Serialize this viewer's choices with opt-out. Never lock every displayed profile.
        var owner = profiles.findByAccountId(account).filter(Profile::active).orElseThrow(ProfileAccess::hidden);
        if (!consent(owner)) return;
        var viewer = owner.getPublicId();
        var visible = feedback.visibleForMeasurement(viewer, new HashSet<>(ids));
        if (visible.isEmpty()) return;
        var entries = new HashMap<UUID,DiscoveryFeedback>();
        feedback.findByViewerAndSubjectIn(viewer,visible).forEach(row -> entries.put(row.getSubject(),row));
        for (var key : visible) {
            var value = entries.computeIfAbsent(key, subject -> new DiscoveryFeedback(viewer,subject));
            value.apply("IMPRESSION");
        }
        feedback.saveAll(entries.values());
    }

    @Transactional
    public void apply(String account, UUID key, String action) {
        if (action == null || !CHOICES.contains(action)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        var pair = profiles.lockForConnection(account,key);
        var owner = pair.stream().filter(p->p.getAccountId().equals(account) && p.active())
                .findFirst().orElseThrow(ProfileAccess::hidden);
        UUID viewer = owner.getPublicId();
        if (viewer.equals(key)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        if (Set.of("VISIT","IMPRESSION").contains(action) && !consent(owner)) return;
        var existing = feedback.findByViewerAndSubject(viewer,key);
        if (Set.of("RESTORE","UNSAVE","RESET","UNDO_WORKED").contains(action)) {
            existing.ifPresent(f -> f.apply(action));
            return;
        }
        var candidate = pair.stream().filter(p->p.getPublicId().equals(key) && p.active())
                .findFirst().orElseThrow(ProfileAccess::hidden);
        boolean connected = requests.hasConnection(account,candidate.getAccountId(),ConnectionRequest.Status.ACCEPTED);
        if (!candidate.getPrivacy().visible(connected) || feedback.blocked(viewer,key)) throw ProfileAccess.hidden();
        if (action.equals("WORKED") && !connected) throw new ResponseStatusException(HttpStatus.CONFLICT);
        if (action.equals("BLOCK") && (connected || requests.hasConnection(account,candidate.getAccountId(),ConnectionRequest.Status.PENDING))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,"Resolve this connection before blocking discovery.");
        }
        var value = existing.orElseGet(() -> new DiscoveryFeedback(viewer,key));
        value.apply(action);
        feedback.save(value);
    }

    // Called with both accounts locked, after closing any pending or accepted request.
    void blockContact(Profile owner, UUID key) {
        var value = feedback.findByViewerAndSubject(owner.getPublicId(), key)
                .orElseGet(() -> new DiscoveryFeedback(owner.getPublicId(), key));
        value.apply("BLOCK");
        feedback.save(value);
    }

    // Both profile rows are already locked by the acceptance transaction.
    public void accepted(Profile owner, Profile partner) {
        if (!consent(owner)) return;
        var row = feedback.findByViewerAndSubject(owner.getPublicId(),partner.getPublicId())
                .orElseGet(() -> new DiscoveryFeedback(owner.getPublicId(),partner.getPublicId()));
        row.apply("ACCEPT");
        feedback.save(row);
    }
}
