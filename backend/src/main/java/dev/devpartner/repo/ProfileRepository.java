package dev.devpartner.repo;

import dev.devpartner.model.Profile;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import java.time.Instant;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * A repository gives the application access to stored profiles through Spring Data JPA.
 * <p>Responsibility — Let ProfileDao find and save profiles, or lock a profile while it is being
 * edited. Discovery uses the same lock when saving feedback or updating older search indexes.
 */
@Repository
public interface ProfileRepository extends JpaRepository<Profile, String> {
    @Query("select count(p)>0 from Profile p where p.accountId=:owner and coalesce(p.accountStatus,'ACTIVE')='ACTIVE'")
    boolean activeAccount(String owner);

    // Lock the owning row before reading its child tables. A waiting editor must see the latest lists.
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p.accountId from Profile p where p.accountId = :accountId")
    Optional<String> lockAccount(String accountId);

    default Optional<Profile> findByAccountId(String accountId) {
        return lockAccount(accountId).flatMap(this::findById);
    }

    Optional<Profile> findByPublicId(UUID publicId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Profile> findFirst100BySearchTextIsNullOrderByAccountId();

    @Modifying
    @Query("update Profile p set p.lastSeen = :time where p.accountId = :accountId")
    void recordDisconnect(String accountId, Instant time);

    boolean existsByHandleAndAccountIdNot(String handle, String accountId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p.accountId from Profile p where p.accountId = :senderId or p.publicId = :recipientKey order by p.accountId")
    List<String> lockPair(String senderId, UUID recipientKey);

    default List<Profile> lockForConnection(String senderId, UUID recipientKey) {
        return findAllById(lockPair(senderId,recipientKey));
    }

}
