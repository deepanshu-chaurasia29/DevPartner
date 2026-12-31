package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.ChatHistory;
import dev.devpartner.dto.ChatMessageView;
import dev.devpartner.dto.SendChatMessage;
import dev.devpartner.model.ChatMessage;
import dev.devpartner.repo.ChatMessageRepository;
import dev.devpartner.repo.ConnectionRequestRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;

/**
 * Chat is available to developers with an accepted connection.
 * <p>Responsibility — Check both participants before loading history or saving a message.
 */
@Service
@RequiredArgsConstructor
public class ChatService {
    private static final int PAGE_SIZE = 50;
    private static final int MAX_BODY_LENGTH = 2000;

    private final ProfileDao profiles;
    private final ConnectionRequestRepository connections;
    private final ChatMessageRepository messages;

    @Transactional(readOnly = true)
    public ChatHistory history(String accountId, UUID partnerKey, Long before) {
        if (before != null && before <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid history cursor.");
        }
        var partner = profiles.findByPublicId(partnerKey).orElseThrow(ChatService::chatUnavailable);
        requireConnection(accountId, partner.getAccountId());
        var latest = messages.readPage(accountId, partner.getAccountId(),
                before == null ? Long.MAX_VALUE : before, PageRequest.of(0, PAGE_SIZE + 1));
        var page = latest.subList(0, Math.min(latest.size(), PAGE_SIZE));
        return new ChatHistory(page.reversed(), latest.size() > PAGE_SIZE ? page.getLast().id() : null);
    }

    @Transactional
    public SavedSend send(String accountId, SendChatMessage input) {
        if (input.recipientKey() == null || input.clientMessageId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a connection and retry your message.");
        }
        String body = cleanBody(input.body());
        var participants = profiles.lockForConnection(accountId, input.recipientKey());
        var sender = participants.stream().filter(p -> accountId.equals(p.getAccountId())).findFirst()
                .orElseThrow(ChatService::chatUnavailable);
        var recipient = participants.stream().filter(p -> input.recipientKey().equals(p.getPublicId())).findFirst()
                .orElseThrow(ChatService::chatUnavailable);
        requireConnection(accountId, recipient.getAccountId());
        if (!recipient.getPrivacy().allowsMessages()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This developer has paused new messages.");
        }

        var existing = messages.findBySender_AccountIdAndClientMessageId(accountId, input.clientMessageId());
        if (existing.isPresent()) {
            var saved = existing.get();
            if (!saved.getRecipient().getAccountId().equals(recipient.getAccountId()) || !saved.getBody().equals(body)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "This draft changed. Send it as a new message.");
            }
            return new SavedSend(recipient.getAccountId(), ChatMessageView.from(saved), false);
        }
        var saved = messages.save(new ChatMessage(sender, recipient, input.clientMessageId(), body));
        return new SavedSend(recipient.getAccountId(), ChatMessageView.from(saved), true);
    }

    @Transactional
    public boolean markRead(String owner, UUID key, long through) {
        String partner = profiles.findByPublicId(key).orElseThrow(ChatService::chatUnavailable).getAccountId();
        requireConnection(owner, partner);
        if (!messages.existsByIdAndRecipient_AccountIdAndSender_AccountId(through, owner, partner)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choose a received message.");
        }
        return messages.markRead(owner, partner, through) > 0;
    }

    private void requireConnection(String accountId, String partnerId) {
        if (accountId.equals(partnerId) || !connections.hasConnection(accountId, partnerId, ACCEPTED)) {
            throw chatUnavailable();
        }
    }

    private static ResponseStatusException chatUnavailable() {
        return new ResponseStatusException(HttpStatus.FORBIDDEN, "Chat is available after a connection request is accepted.");
    }

    private static String cleanBody(String value) {
        String body = value == null ? "" : value.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (body.isBlank() || body.length() > MAX_BODY_LENGTH
                || body.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n' && c != '\t')) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a message of 1 to 2,000 characters.");
        }
        return body;
    }

    /**
     * This is the result of committing a send.
     * <p>Responsibility — Route the saved message to its recipient and acknowledge duplicate retries.
     */
    public record SavedSend(String recipientAccountId, ChatMessageView message, boolean created) {}
}
