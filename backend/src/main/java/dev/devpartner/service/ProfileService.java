package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.DeveloperMatch;
import dev.devpartner.dto.DeveloperMatch.ConnectionState;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.exception.StaleSkillsException;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.data.domain.SliceImpl;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * A service coordinates the work needed to complete a user request.
 * <p>Responsibility — Load the signed-in profile, check for conflicting edits and combine each
 * page of skill matches with the user's invitation status.
 */
@Service
@RequiredArgsConstructor
public class ProfileService {
    private final ProfileDao profiles;
    private final SkillPolicy skills;
    private final DiscoveryService discovery;
    private final ProfileChanges changes;

    @Transactional
    public void signIn(AccountIdentity identity) {
        profiles.saveIdentity(identity);
    }

    @Transactional(readOnly = true)
    public ProfileResponse currentProfile(AccountIdentity identity) {
        var profile = profiles.find(identity.accountId()).orElseGet(() -> new Profile(identity));
        if (!profile.active()) throw ProfileAccess.hidden();
        return ProfileResponse.from(profile);
    }

    @Transactional
    public ProfileResponse updateSkills(AccountIdentity identity, List<String> input, List<String> originalSkills) {
        var normalized = skills.normalize(input);
        // saveIdentity locks the existing row until this transaction finishes.
        var profile = profiles.saveIdentity(identity);
        if (!profile.active()) throw ProfileAccess.hidden();
        var saved = profile.getSkills();
        if (!saved.equals(originalSkills == null ? List.of() : originalSkills) && !saved.equals(normalized)) {
            throw new StaleSkillsException(ProfileResponse.from(profile));
        }
        profile.replaceSkills(normalized);
        if (!saved.equals(normalized)) changes.notifyFriends(profile.getAccountId());
        return ProfileResponse.from(profile);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Slice<DeveloperMatch> findMatches(AccountIdentity identity, int page) {
        if (page < 0 || page > Integer.MAX_VALUE / DiscoveryService.PAGE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a valid search page.");
        }
        var pageable = PageRequest.of(page, DiscoveryService.PAGE);
        var owner = profiles.find(identity.accountId()).filter(Profile::active);
        if (owner.isEmpty() || owner.get().matchingSkills().isEmpty() || page >= DiscoveryService.MAX_PAGES) {
            return new SliceImpl<>(List.of(), pageable, false);
        }
        var matches = discovery.similar(owner.get(), page);
        var cards = matches.results().stream().map(row -> new DeveloperMatch(row.developerKey(), row.username(),
                row.name(), row.avatar(), row.sharedSkillCount(), row.searchedSkillCount(), row.matchPercentage(),
                row.confidence(), ConnectionState.valueOf(row.connectionState()))).toList();
        return new SliceImpl<>(cards, pageable, matches.hasNext());
    }
}
