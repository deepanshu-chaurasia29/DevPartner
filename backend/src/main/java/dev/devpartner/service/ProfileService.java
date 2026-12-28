package dev.devpartner.service;

import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.DeveloperMatch;
import dev.devpartner.dto.DeveloperMatch.ConnectionState;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ConnectionRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

import static dev.devpartner.service.SkillPolicy.MIN_SHARED_SKILLS;

/**
 * A service coordinates the work needed to complete a user request.
 * <p>Responsibility — Create or load profiles at sign-in and ask SkillPolicy to check edits before
 * ProfileDao saves them. For search, compare the user's saved skills with those of other accounts.
 */
@Service
public class ProfileService {
    private final ProfileDao profiles;
    private final SkillPolicy skills;
    private final ConnectionRequestRepository requests;

    public ProfileService(ProfileDao profiles, SkillPolicy skills, ConnectionRequestRepository requests) {
        this.profiles = profiles;
        this.skills = skills;
        this.requests = requests;
    }

    @Transactional
    public void signIn(AccountIdentity identity) {
        profiles.saveIdentity(identity);
    }

    @Transactional(readOnly = true)
    public ProfileResponse currentProfile(AccountIdentity identity) {
        var profile = profiles.find(identity.accountId()).orElseGet(() -> new Profile(identity));
        return ProfileResponse.from(profile);
    }

    @Transactional
    public ProfileResponse updateSkills(AccountIdentity identity, List<String> input) {
        var normalized = skills.normalize(input);
        return ProfileResponse.from(profiles.replaceSkills(identity, normalized));
    }

    @Transactional(readOnly = true)
    public List<DeveloperMatch> findMatches(AccountIdentity identity) {
        var ownSkills = skills.matchKeys(profiles.find(identity.accountId()).map(Profile::getSkills).orElse(List.of()));
        if (ownSkills.size() < MIN_SHARED_SKILLS) {
            return List.of();
        }

        var outgoingStatuses = requests.findOutgoingStatuses(identity.accountId()).stream()
                .collect(Collectors.toMap(ConnectionRequestRepository.OutgoingStatus::getRecipientKey,
                        ConnectionRequestRepository.OutgoingStatus::getStatus));
        return profiles.findMatchCandidates(identity.accountId()).stream()
                .map(candidate -> new DeveloperMatch(candidate.getPublicId(), candidate.getUsername(),
                        candidate.getDisplayName(), skills.sharedCount(ownSkills, List.of(candidate.getSkills())),
                        matchState(outgoingStatuses.get(candidate.getPublicId()))))
                .filter(match -> match.sharedSkillCount() >= MIN_SHARED_SKILLS)
                .sorted(Comparator.comparingInt(DeveloperMatch::sharedSkillCount).reversed()
                        .thenComparing(DeveloperMatch::developerKey))
                .toList();
    }

    private ConnectionState matchState(Status outgoing) {
        if (outgoing == Status.PENDING) return ConnectionState.REQUEST_SENT;
        if (outgoing == Status.REJECTED) return ConnectionState.CLOSED;
        return ConnectionState.AVAILABLE;
    }
}
