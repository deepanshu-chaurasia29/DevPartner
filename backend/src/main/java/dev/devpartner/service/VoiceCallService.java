package dev.devpartner.service;

import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.VoiceEvent;
import dev.devpartner.dto.VoiceIceConfiguration;
import dev.devpartner.dto.VoiceSignal;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ConnectionRequestRepository;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;

/**
 * A voice call is a temporary session between two developers with an accepted connection.
 * <p>Responsibility — Authorize its actions and send private signaling only to the participating tabs.
 */
@Service
public class VoiceCallService {
    private static final String QUEUE = "/queue/voice";
    private static final Duration RING_TIME = Duration.ofSeconds(30);
    private static final Duration NEGOTIATION_TIME = Duration.ofSeconds(45);
    private final ProfileDao profiles;
    private final ConnectionRequestRepository connections;
    private final VoiceIceService ice;
    private final SimpUserRegistry users;
    private final SimpMessagingTemplate broker;
    private final Map<UUID, Call> calls = new HashMap<>();
    private final Map<String, UUID> byAccount = new HashMap<>();

    public VoiceCallService(ProfileDao profiles, ConnectionRequestRepository connections, VoiceIceService ice,
                            SimpUserRegistry users, SimpMessagingTemplate broker) {
        this.profiles = profiles;
        this.connections = connections;
        this.ice = ice;
        this.users = users;
        this.broker = broker;
    }

    public synchronized void signal(String account, String socket, VoiceSignal signal) {
        if (signal.callId() == null || signal.action() == null) return;
        if (signal.action() == VoiceSignal.Action.INVITE) {
            invite(account, socket, signal);
            return;
        }

        var call = calls.get(signal.callId());
        if (call == null || !call.includes(account, socket)) {
            if (signal.action() != VoiceSignal.Action.HANG_UP) {
                send(socket, VoiceEvent.state(signal.callId(), "ERROR", "UNAVAILABLE"));
            }
            return;
        }
        boolean caller = account.equals(call.caller.account());
        switch (signal.action()) {
            case ACCEPT -> {
                if (!caller && call.acceptedAt == null) {
                    call.calleeSocket = socket;
                    call.acceptedAt = Instant.now();
                    for (String other : call.ringingSockets) {
                        if (!other.equals(socket)) send(other, VoiceEvent.state(call.id, "ENDED", "ANSWERED_ELSEWHERE"));
                    }
                    call.ringingSockets.clear();
                    both(call, "ACCEPTED", null);
                }
            }
            case DECLINE -> {
                if (!caller && call.acceptedAt == null) end(call, "DECLINED");
            }
            case HANG_UP -> end(call, "HUNG_UP");
            case OFFER -> {
                if (caller && call.acceptedAt != null && !call.offered && validSdp(signal.sdp())) {
                    call.offered = true;
                    relay(call, true, new VoiceEvent(call.id, "OFFER", null, null, signal.sdp(), null));
                }
            }
            case ANSWER -> {
                if (!caller && call.offered && !call.answered && validSdp(signal.sdp())) {
                    call.answered = true;
                    relay(call, false, new VoiceEvent(call.id, "ANSWER", null, null, signal.sdp(), null));
                }
            }
            case ICE -> {
                if (call.acceptedAt != null && validIce(signal.candidate())) {
                    relay(call, caller, new VoiceEvent(call.id, "ICE", null, null, null, signal.candidate()));
                }
            }
            case INVITE -> { /* Already handled above. */ }
        }
    }

    private void invite(String account, String socket, VoiceSignal signal) {
        UUID id = signal.callId();
        if (!ice.available()) {
            send(socket, VoiceEvent.state(id, "ERROR", "RELAY_NOT_CONFIGURED"));
            return;
        }
        if (byAccount.containsKey(account) || calls.containsKey(id)) {
            send(socket, VoiceEvent.state(id, "ERROR", "BUSY"));
            return;
        }
        Profile caller = profiles.find(account).orElse(null);
        Profile callee = signal.recipientKey() == null ? null : profiles.findByPublicId(signal.recipientKey()).orElse(null);
        if (caller == null || callee == null || account.equals(callee.getAccountId())
                || !connections.hasConnection(account, callee.getAccountId(), ACCEPTED)) {
            send(socket, VoiceEvent.state(id, "ERROR", "CONNECTION_REQUIRED"));
            return;
        }
        if (byAccount.containsKey(callee.getAccountId())) {
            send(socket, VoiceEvent.state(id, "ERROR", "BUSY"));
            return;
        }
        Set<String> listening = listeningSockets(callee.getAccountId());
        if (listening.isEmpty()) {
            send(socket, VoiceEvent.state(id, "ERROR", "OFFLINE"));
            return;
        }
        var call = new Call(id, new Person(caller.getAccountId(), caller.getPublicId()),
                new Person(callee.getAccountId(), callee.getPublicId()), socket, listening);
        calls.put(id, call);
        byAccount.put(account, id);
        byAccount.put(callee.getAccountId(), id);
        send(socket, VoiceEvent.state(id, "RINGING", null));
        for (String tab : listening) {
            send(tab, new VoiceEvent(id, "INCOMING", caller.getDisplayName(), null, null, null));
        }
    }

    public synchronized VoiceIceConfiguration configuration(String account, UUID callId) {
        var call = calls.get(callId);
        if (call == null || call.acceptedAt == null
                || !(account.equals(call.caller.account()) || account.equals(call.callee.account()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Voice configuration requires an accepted call.");
        }
        UUID participant = account.equals(call.caller.account()) ? call.caller.publicId() : call.callee.publicId();
        return ice.credentials(participant, call.acceptedAt);
    }

    @EventListener
    public synchronized void socketDisconnected(SessionDisconnectEvent event) {
        if (event.getUser() == null) return;
        String account = event.getUser().getName();
        var call = calls.get(byAccount.get(account));
        String socket = event.getSessionId();
        if (call == null || !call.includes(account, socket)) return;
        if (call.acceptedAt != null || account.equals(call.caller.account())) {
            end(call, "DISCONNECTED");
        } else {
            call.ringingSockets.remove(socket);
            if (call.ringingSockets.isEmpty()) end(call, "DISCONNECTED");
        }
    }

    @Scheduled(fixedDelay = 1000)
    public synchronized void expireCalls() {
        Instant now = Instant.now();
        for (Call call : List.copyOf(calls.values())) {
            if (call.acceptedAt == null && !now.isBefore(call.createdAt.plus(RING_TIME))) {
                end(call, "NO_ANSWER");
            } else if (call.acceptedAt != null && !call.answered && !now.isBefore(call.acceptedAt.plus(NEGOTIATION_TIME))) {
                end(call, "NETWORK_FAILED");
            }
        }
    }

    private Set<String> listeningSockets(String account) {
        var user = users.getUser(account);
        var listening = new HashSet<String>();
        if (user != null) {
            for (var session : user.getSessions()) {
                if (session.getSubscriptions().stream().anyMatch(s -> ("/user" + QUEUE).equals(s.getDestination()))) {
                    listening.add(session.getId());
                }
            }
        }
        return listening;
    }

    private void relay(Call call, boolean fromCaller, VoiceEvent event) {
        send(fromCaller ? call.calleeSocket : call.callerSocket, event);
    }

    private void both(Call call, String type, String reason) {
        var event = VoiceEvent.state(call.id, type, reason);
        send(call.callerSocket, event);
        if (call.calleeSocket != null) send(call.calleeSocket, event);
        else for (String tab : call.ringingSockets) send(tab, event);
    }

    private void end(Call call, String reason) {
        calls.remove(call.id);
        byAccount.remove(call.caller.account(), call.id);
        byAccount.remove(call.callee.account(), call.id);
        both(call, "ENDED", reason);
    }

    private void send(String socket, VoiceEvent event) {
        var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        headers.setSessionId(socket);
        headers.setLeaveMutable(true);
        // Using the session ID as the destination keeps delivery on that socket if it disconnects.
        broker.convertAndSendToUser(socket, QUEUE, event, headers.getMessageHeaders());
    }

    private static boolean validSdp(String sdp) {
        return sdp != null && sdp.startsWith("v=0") && sdp.length() <= 12_000;
    }

    private static boolean validIce(VoiceSignal.IceCandidate candidate) {
        return candidate != null && candidate.candidate() != null
                && candidate.candidate().startsWith("candidate:") && candidate.candidate().length() <= 2048
                && (candidate.sdpMid() == null || candidate.sdpMid().length() <= 64)
                && (candidate.usernameFragment() == null || candidate.usernameFragment().length() <= 256);
    }

    /**
     * This identifies a signed-in participant on the server.
     * <p>Responsibility — Keep account identifiers for routing and public keys for issuing ICE credentials.
     */
    private record Person(String account, UUID publicId) {}

    /**
     * This is the in-memory state of one ringing or accepted call.
     * <p>Responsibility — Bind call actions to the caller tab and the tab that accepts the invitation.
     */
    private static class Call {
        private final UUID id;
        private final Person caller;
        private final Person callee;
        private final String callerSocket;
        private final Set<String> ringingSockets;
        private final Instant createdAt = Instant.now();
        private String calleeSocket;
        private Instant acceptedAt;
        private boolean offered;
        private boolean answered;

        Call(UUID id, Person caller, Person callee, String callerSocket, Set<String> ringingSockets) {
            this.id = id;
            this.caller = caller;
            this.callee = callee;
            this.callerSocket = callerSocket;
            this.ringingSockets = ringingSockets;
        }

        boolean includes(String account, String socket) {
            if (account.equals(caller.account())) return callerSocket.equals(socket);
            return account.equals(callee.account())
                    && (calleeSocket == null ? ringingSockets.contains(socket) : calleeSocket.equals(socket));
        }
    }
}
