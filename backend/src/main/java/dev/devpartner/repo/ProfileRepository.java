package dev.devpartner.repo;

import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.model.Profile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A repository gives the application access to stored profiles through Spring Data JPA.
 * <p>Responsibility — Let ProfileDao find and save profiles, or lock a profile while it is being
 * edited. Read public profile details and skills for developer search.
 */
@Repository
public interface ProfileRepository extends JpaRepository<Profile, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Profile> findByAccountId(String accountId);

    Optional<Profile> findByPublicId(UUID publicId);

    @Query("""
            select p.publicId as publicId, p.username as username, p.displayName as displayName, p.skills as skills
            from Profile p
            where p.accountId <> :accountId and not exists (
                select r.id from ConnectionRequest r where r.status = :accepted
                  and ((r.sender.accountId = :accountId and r.recipient = p)
                    or (r.recipient.accountId = :accountId and r.sender = p))
            )
            """)
    List<MatchCandidate> findUnconnectedCandidates(String accountId, Status accepted);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Profile p where p.accountId = :senderId or p.publicId = :recipientKey order by p.accountId")
    List<Profile> lockForConnection(String senderId, UUID recipientKey);

    /**
     * A projection reads selected fields from a profile row.
     * <p>Responsibility — Give ProfileService the names, reference and skills it needs for search.
     */
    interface MatchCandidate {
        UUID getPublicId();
        String getUsername();
        String getDisplayName();
        String[] getSkills();
    }
}
