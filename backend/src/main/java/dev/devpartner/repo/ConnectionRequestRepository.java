package dev.devpartner.repo;

import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.model.ConnectionRequest.Status;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * This repository reads and writes connection requests and their decisions.
 * <p>Responsibility — Find invitations for the inbox and list accepted partners in either direction.
 */
public interface ConnectionRequestRepository extends JpaRepository<ConnectionRequest, Long> {
    Optional<ConnectionRequest> findBySender_AccountIdAndRecipient_AccountId(String senderId, String recipientId);

    @Query("""
            select r.recipient.publicId as recipientKey, r.status as status
            from ConnectionRequest r where r.sender.accountId = :senderId
            """)
    List<OutgoingStatus> findOutgoingStatuses(String senderId);

    @EntityGraph(attributePaths = "sender")
    List<ConnectionRequest> findAllByRecipient_AccountIdAndStatusOrderByCreatedAtDescIdDesc(String recipientId, Status status);

    @Query("""
            select distinct new dev.devpartner.dto.ConnectedDeveloper(p.publicId, p.username, p.displayName)
            from ConnectionRequest r, Profile p
            where r.status = :status
              and ((r.sender.accountId = :accountId and p = r.recipient)
                or (r.recipient.accountId = :accountId and p = r.sender))
            order by p.displayName, p.publicId
            """)
    List<ConnectedDeveloper> findPartners(String accountId, Status status);

    @Query("""
            select count(r) > 0 from ConnectionRequest r where r.status = :status
              and ((r.sender.accountId = :first and r.recipient.accountId = :second)
                or (r.sender.accountId = :second and r.recipient.accountId = :first))
            """)
    boolean hasConnection(String first, String second, Status status);

    /**
     * This projection selects the status of a request the current account sent.
     * <p>Responsibility — Let search display that request without loading its full record.
     */
    interface OutgoingStatus {
        UUID getRecipientKey();
        Status getStatus();
    }
}
