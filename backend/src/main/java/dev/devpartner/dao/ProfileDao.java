package dev.devpartner.dao;

import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ProfileRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * DAO stands for Data Access Object.
 * <p>Responsibility — Use ProfileRepository to find or create the user's profile and apply the
 * changes requested by ProfileService.
 */
@Repository
public class ProfileDao {
    private final ProfileRepository profiles;

    public ProfileDao(ProfileRepository profiles) {
        this.profiles = profiles;
    }

    public Optional<Profile> find(String accountId) {
        return profiles.findById(accountId);
    }

    public Profile saveIdentity(AccountIdentity identity) {
        var existing = profiles.findByAccountId(identity.accountId());
        if (existing.isEmpty()) {
            return profiles.save(new Profile(identity));
        }
        var profile = existing.get();
        profile.refreshIdentity(identity);
        return profile;
    }

    public Profile replaceSkills(AccountIdentity identity, List<String> skills) {
        Profile profile = saveIdentity(identity);
        profile.replaceSkills(skills);
        return profile;
    }
}
