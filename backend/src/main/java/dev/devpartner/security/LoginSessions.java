package dev.devpartner.security;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * This registry tracks active browser sessions in this Spring Boot instance.
 * <p>Responsibility — End sessions and their sockets when their sign-in method is disconnected.
 */
@Component
public class LoginSessions implements HttpSessionListener {
    private final Map<HttpSession,String> active = new ConcurrentHashMap<>();

    public void track(HttpSession session, String login) { active.put(session, login); }

    @Override
    public void sessionDestroyed(HttpSessionEvent event) { active.remove(event.getSession()); }

    public void revoke(String login) {
        active.forEach((session, key) -> {
            if (key.equals(login) && active.remove(session, key)) {
                try { session.invalidate(); }
                catch (IllegalStateException expired) { /* Already signed out. */ }
            }
        });
    }
}
