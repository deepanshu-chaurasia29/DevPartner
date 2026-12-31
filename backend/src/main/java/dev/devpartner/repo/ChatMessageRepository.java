package dev.devpartner.repo;

import org.springframework.data.jpa.repository.Modifying;
import dev.devpartner.dto.ChatMessageView;
import dev.devpartner.model.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * This repository stores messages and reads one conversation at a time.
 * <p>Responsibility — Find retried sends and page through the history of the two named participants.
 */
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    Optional<ChatMessage> findBySender_AccountIdAndClientMessageId(String senderId, UUID clientMessageId);

    @Modifying
    @Query("""
            update ChatMessage m set m.unread=false
            where m.recipient.accountId=:owner and m.sender.accountId=:partner and m.unread=true and m.id<=:through
            """)
    int markRead(String owner, String partner, long through);

    boolean existsByIdAndRecipient_AccountIdAndSender_AccountId(Long id, String owner, String partner);

    @Query("""
            select count(m) from ChatMessage m where m.recipient.accountId=:owner and m.unread=true
            and coalesce(m.sender.accountStatus,'ACTIVE')='ACTIVE'
            and exists (select 1 from ConnectionRequest r where r.status=ACCEPTED and
                ((r.sender=m.sender and r.recipient=m.recipient) or (r.sender=m.recipient and r.recipient=m.sender)))
            """)
    long unreadCount(String owner);

    @Query("""
            select m.sender.publicId as peer, count(m) as total from ChatMessage m
            where m.recipient.accountId=:owner and m.unread=true and m.sender.publicId in :keys
            group by m.sender.publicId
            """)
    List<Unread> unreadFor(String owner, List<UUID> keys);

    /** Responsibility — Report a count for a visible conversation without returning message text. */
    interface Unread {
        UUID getPeer();
        long getTotal();
    }

    @Query("""
            select new dev.devpartner.dto.ChatMessageView(
                cast(m.id as String), m.sender.publicId, m.recipient.publicId, m.clientMessageId, m.body, m.createdAt)
            from ChatMessage m
            where m.id < :before
              and ((m.sender.accountId = :first and m.recipient.accountId = :second)
                or (m.sender.accountId = :second and m.recipient.accountId = :first))
            order by m.id desc
            """)
    List<ChatMessageView> readPage(String first, String second, long before, Pageable page);
}
