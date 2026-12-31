package dev.devpartner.dao;

import lombok.RequiredArgsConstructor;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ProfileRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * DAO stands for Data Access Object.
 * <p>Responsibility — Find or create a profile and lock it for changes by the profile and connection services.
 */
@Repository
@RequiredArgsConstructor
public class ProfileDao {
    private final ProfileRepository profiles;

    public Optional<Profile> find(String accountId) {
        return profiles.findById(accountId);
    }

    public Optional<Profile> findByPublicId(UUID publicId) {
        return profiles.findByPublicId(publicId);
    }

    public List<Profile> lockForConnection(String senderId, UUID recipientKey) {
        return profiles.lockForConnection(senderId, recipientKey);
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
}
