package dev.devpartner.service;

import dev.devpartner.dto.NetworkPage;
import dev.devpartner.dto.NetworkPage.Person;
import dev.devpartner.repo.ChatMessageRepository;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.ConnectionRequestRepository.Contact;
import dev.devpartner.repo.ProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/** The signed-in dashboard needs counts everywhere and lists only when opened.
 * <p>Responsibility — Read a single directory page and attach unread totals for the visible partners.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class NetworkService {
    private static final int SIZE = 20;
    private final ConnectionRequestRepository requests;
    private final ChatMessageRepository messages;
    private final ProfileRepository profiles;

    public NetworkPage.Counts counts(String owner) {
        requireActive(owner);
        return new NetworkPage.Counts(requests.incomingCount(owner), requests.partnerCount(owner), messages.unreadCount(owner));
    }

    public NetworkPage page(String owner, String section, long before, UUID selected) {
        requireActive(owner);
        boolean partners = "partners".equals(section);
        if (before <= 0 || !Set.of("incoming","sent","partners").contains(section) || (!partners && selected != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var rows = requests.directory(owner, section, before, null, PageRequest.of(0, SIZE + 1));
        var visible = rows.subList(0, Math.min(rows.size(), SIZE));
        var unread = new HashMap<UUID, Long>();
        if (partners && !visible.isEmpty()) {
            var keys = visible.stream().map(Contact::getPeer).toList();
            messages.unreadFor(owner, keys).forEach(row -> unread.put(row.getPeer(), row.getTotal()));
        }
        var people = visible.stream().map(row -> person(row, unread.getOrDefault(row.getPeer(), 0L))).toList();
        Person current = selected == null ? null : people.stream().filter(p -> selected.equals(p.developerKey()))
                .findFirst().orElseGet(() -> requests.directory(owner, section, Long.MAX_VALUE, selected, PageRequest.of(0, 1))
                        .stream().findFirst().map(row -> person(row, 0)).orElse(null));
        return new NetworkPage(people, rows.size() > SIZE ? Long.toString(visible.getLast().getCursor()) : null, current);
    }

    private Person person(Contact row, long unread) {
        return new Person(row.getPeer(),row.getUsername(),row.getName(),row.getAvatar(),row.getMessages(),
                row.getCalls(),row.getIntroduction(),unread);
    }

    private void requireActive(String owner) {
        if (!profiles.activeAccount(owner)) throw ProfileAccess.hidden();
    }
}
