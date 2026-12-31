package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.ProfileDao;
import dev.devpartner.model.Profile;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.DiscoveryFeedbackRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import java.util.UUID;

/**
 * This access check applies to profile pages and direct media requests.
 * <p>Responsibility — Verify the relationship before disclosing fields or reading any private attachment.
 */
@Service
@RequiredArgsConstructor
public class ProfileAccess {
    private final ProfileDao profiles;
    private final ConnectionRequestRepository connections;
    private final DiscoveryFeedbackRepository feedback;

    public View check(String viewer, UUID key) {
        var profile = profiles.findByPublicId(key).orElseThrow(ProfileAccess::hidden);
        boolean owner = profile.getAccountId().equals(viewer);
        if (!profile.active()) throw hidden();
        if (!owner) {
            var current = profiles.find(viewer).filter(Profile::active).orElseThrow(ProfileAccess::hidden);
            if (feedback.blocked(current.getPublicId(),key)) throw hidden();
        }
        boolean friend = !owner && connections.hasConnection(viewer, profile.getAccountId(), Status.ACCEPTED);
        if (!owner && !profile.getPrivacy().visible(friend)) throw hidden();
        return new View(profile, owner, friend);
    }

    public static ResponseStatusException hidden() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }

    /** An approved visit. Responsibility — Check a separate audience for each optional detail. */
    public record View(Profile profile, boolean owner, boolean connected) {
        public boolean allows(String audience) { return owner || profile.getPrivacy().permits(audience, connected); }
    }
}
