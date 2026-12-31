package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Set;

/**
 * This component delivers private updates to signed-in browser tabs.
 * <p>Responsibility — Find the account's subscribed tabs and send each one its own STOMP message.
 */
@Component
@RequiredArgsConstructor
public class PrivateMessages {
    private final SimpUserRegistry users;
    private final SimpMessagingTemplate broker;

    public void sendToAccount(String account, String queue, Object payload) {
        for (var socket : listeningSockets(account, queue)) {
            sendToSocket(socket, queue, payload);
        }
    }

    Set<String> listeningSockets(String account, String queue) {
        var listening = new HashSet<String>();
        var user = users.getUser(account);
        if (user == null) return listening;
        for (var session : user.getSessions()) {
            if (session.getSubscriptions().stream().anyMatch(s -> ("/user" + queue).equals(s.getDestination()))) {
                listening.add(session.getId());
            }
        }
        return listening;
    }

    void sendToSocket(String socket, String queue, Object payload) {
        // Spring's ordered delivery changes the headers for each destination.
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId(socket);
        headers.setLeaveMutable(true);
        broker.convertAndSendToUser(socket, queue, payload, headers.getMessageHeaders());
    }
}
