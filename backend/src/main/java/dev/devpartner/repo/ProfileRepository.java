package dev.devpartner.repo;

import dev.devpartner.model.Profile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * A repository gives the application access to stored profiles through Spring Data JPA.
 * <p>Responsibility — Let ProfileDao find and save profiles, or lock a profile while it is being
 * edited.
 */
@Repository  // construvtor injection
public interface ProfileRepository extends JpaRepository<Profile, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Profile> findByAccountId(String accountId);
}
