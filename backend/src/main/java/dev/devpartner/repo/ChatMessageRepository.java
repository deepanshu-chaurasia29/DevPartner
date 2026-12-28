package dev.devpartner.repo;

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
