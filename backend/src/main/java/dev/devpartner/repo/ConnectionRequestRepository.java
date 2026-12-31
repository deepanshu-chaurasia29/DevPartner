package dev.devpartner.repo;

import org.springframework.data.domain.Pageable;
import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.dto.IncomingConnectionRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * This repository reads and writes connection requests and their decisions.
 * <p>Responsibility — Find invitations for the inbox and list accepted partners in either direction.
 */
public interface ConnectionRequestRepository extends JpaRepository<ConnectionRequest, Long> {
    Optional<ConnectionRequest> findBySender_AccountIdAndRecipient_AccountId(String senderId, String recipientId);

    @Query("""
            select r.recipient.publicId as recipientKey, r.status as status
            from ConnectionRequest r where r.sender.accountId = :senderId and r.recipient.publicId in :keys
            """)
    List<OutgoingStatus> findOutgoingStatuses(String senderId, List<UUID> keys);

    @Query("""
            select r.sender.publicId from ConnectionRequest r
            where r.recipient.accountId = :recipientId and r.status = :status and r.sender.publicId in :keys
            """)
    Set<UUID> findIncomingKeys(String recipientId, Status status, List<UUID> keys);

    @Query("""
            select count(r) from ConnectionRequest r where r.recipient.accountId=:owner and r.status=PENDING
            and coalesce(r.sender.accountStatus,'ACTIVE')='ACTIVE'
            """)
    long incomingCount(String owner);

    @Query("""
            select count(distinct case when r.sender.accountId=:owner then r.recipient.accountId else r.sender.accountId end)
            from ConnectionRequest r where r.status=ACCEPTED and (r.sender.accountId=:owner or r.recipient.accountId=:owner)
            and coalesce(r.sender.accountStatus,'ACTIVE')='ACTIVE' and coalesce(r.recipient.accountStatus,'ACTIVE')='ACTIVE'
            """)
    long partnerCount(String owner);

    // The newest row represents a pair even in older databases with crossed, accepted requests.
    @Query("""
            select r.id as cursor, p.publicId as peer, coalesce(p.handle,p.username) as username,
              p.displayName as name, case when p.privacy.visibility='private' or
              (:section<>'partners' and p.privacy.visibility='connections') then null else p.customAvatar end as avatar,
              case when :section='partners' then coalesce(p.privacy.messages,'connections') else null end as messages,
              case when :section='partners' then coalesce(p.privacy.calls,'connections') else null end as calls,
              r.introduction as introduction
            from ConnectionRequest r, Profile p
            where r.id < :before and p.publicId=coalesce(:selected,p.publicId)
              and coalesce(p.accountStatus,'ACTIVE')='ACTIVE'
              and ((:section='incoming' and r.status=PENDING and r.recipient.accountId=:owner and p=r.sender)
                or (:section='sent' and r.status=PENDING and r.sender.accountId=:owner and p=r.recipient)
                or (:section='partners' and r.status=ACCEPTED and
                   ((r.sender.accountId=:owner and p=r.recipient) or (r.recipient.accountId=:owner and p=r.sender))
                   and not exists (select 1 from ConnectionRequest newer where newer.sender=r.recipient
                     and newer.recipient=r.sender and newer.status=ACCEPTED and newer.id>r.id)))
            order by r.id desc
            """)
    List<Contact> directory(String owner, String section, long before, UUID selected, Pageable limit);

    /** Responsibility — Read only the labels needed by a page of the signed-in member's directory. */
    interface Contact {
        long getCursor();
        UUID getPeer();
        String getUsername();
        String getName();
        String getAvatar();
        String getMessages();
        String getCalls();
        String getIntroduction();
    }

    // Fetch the inbox label and permitted thumbnail without hydrating each full profile and skill list.
    @Query("""
            select new dev.devpartner.dto.IncomingConnectionRequest(s.publicId, coalesce(s.handle,s.username),
                s.displayName, case when coalesce(s.privacy.visibility,'members')='members' then s.customAvatar else null end, r.introduction)
            from ConnectionRequest r join r.sender s
            where r.recipient.accountId = :recipientId and r.status = :status
              and coalesce(s.accountStatus,'ACTIVE') = 'ACTIVE'
              and coalesce(r.recipient.accountStatus,'ACTIVE') = 'ACTIVE'
            order by r.createdAt desc, r.id desc
            """)
    List<IncomingConnectionRequest> findInbox(String recipientId, Status status);

    @Query("""
            select distinct new dev.devpartner.dto.ConnectedDeveloper(p.publicId, coalesce(p.handle,p.username), p.displayName,
                case when p.privacy.visibility = 'private' then null else p.customAvatar end,
                coalesce(p.privacy.messages,'connections'), coalesce(p.privacy.calls,'connections'))
            from ConnectionRequest r, Profile p
            where r.status = :status
              and coalesce(r.sender.accountStatus,'ACTIVE') = 'ACTIVE'
              and coalesce(r.recipient.accountStatus,'ACTIVE') = 'ACTIVE'
              and ((r.sender.accountId = :accountId and p = r.recipient)
                or (r.recipient.accountId = :accountId and p = r.sender))
            order by p.displayName, p.publicId
            """)
    List<ConnectedDeveloper> findPartners(String accountId, Status status);

    @Query("""
            select distinct case when r.sender.accountId = :owner then r.recipient.accountId else r.sender.accountId end
            from ConnectionRequest r where r.status = :status
              and coalesce(r.sender.accountStatus,'ACTIVE') = 'ACTIVE'
              and coalesce(r.recipient.accountStatus,'ACTIVE') = 'ACTIVE'
              and (r.sender.accountId = :owner or r.recipient.accountId = :owner)
            """)
    Set<String> findPartnerAccounts(String owner, Status status);

    @Query("""
            select count(r) > 0 from ConnectionRequest r where r.status = :status
              and coalesce(r.sender.accountStatus,'ACTIVE') = 'ACTIVE'
              and coalesce(r.recipient.accountStatus,'ACTIVE') = 'ACTIVE'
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
