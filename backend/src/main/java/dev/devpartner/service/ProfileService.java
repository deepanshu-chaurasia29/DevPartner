package dev.devpartner.service;

import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * A service coordinates the work needed to complete a user request.
 * <p>Responsibility — Create or load profiles at sign-in and ask SkillPolicy to check edits before
 * ProfileDao saves them.
 */
@Service
public class ProfileService {
    private final ProfileDao profiles;
    private final SkillPolicy skills;

    public ProfileService(ProfileDao profiles, SkillPolicy skills) {
        this.profiles = profiles;
        this.skills = skills;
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
}
