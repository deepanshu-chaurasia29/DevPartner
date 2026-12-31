package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.repo.ProfileRepository;
import java.time.Instant;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * A presence record remembers when a student's browser disconnected.
 * <p>Responsibility — Save the last disconnect time. StudentService checks live tabs and privacy before showing it.
 */
@Component
@RequiredArgsConstructor
public class StudentPresence {
    private final ProfileRepository profiles;

    @Transactional
    @EventListener
    public void disconnected(SessionDisconnectEvent event) {
        if (event.getUser() != null) profiles.recordDisconnect(event.getUser().getName(), Instant.now());
    }
}
