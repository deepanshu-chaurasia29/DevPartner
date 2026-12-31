package dev.devpartner.controller;

import dev.devpartner.dto.NetworkPage;
import dev.devpartner.service.NetworkService;
import org.springframework.web.bind.annotation.RequestParam;
import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.dto.IncomingConnectionRequest;
import dev.devpartner.dto.SendConnectionRequest;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ConnectionRequestService;
import dev.devpartner.service.ConnectionRequestService.ConnectionUpdate;
import dev.devpartner.service.PrivateMessages;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

import static dev.devpartner.model.ConnectionRequest.Status.ACCEPTED;
import static dev.devpartner.model.ConnectionRequest.Status.REJECTED;

/**
 * These endpoints connect the dashboard to the request inbox and connections list.
 * <p>Responsibility — Handle invitations, read the signed-in account's lists and deliver committed changes.
 */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
public class ConnectionRequestController {
    private final ConnectionRequestService requests;
    private final OAuthIdentityMapper identities;
    private final PrivateMessages messages;
    private final NetworkService network;

    @GetMapping("/network")
    public NetworkPage.Counts counts(OAuth2AuthenticationToken auth) {
        return network.counts(identities.from(auth).accountId());
    }

    @GetMapping("/network/{section}")
    public NetworkPage directory(OAuth2AuthenticationToken auth, @PathVariable String section,
            @RequestParam(required = false) Long before,
            @RequestParam(required = false) UUID selected) {
        return network.page(identities.from(auth).accountId(), section, before == null ? Long.MAX_VALUE : before, selected);
    }

    @SubscribeMapping("/connections.ready")
    public String ready() {
        return "ready";
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void notifyAccount(ConnectionUpdate update) {
        messages.sendToAccount(update.accountId(), "/queue/connections", update.notification());
    }

    @PostMapping("/connection-requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(OAuth2AuthenticationToken auth, @RequestBody SendConnectionRequest request) {
        requests.send(identities.from(auth), request.recipientKey(), request.introduction());
    }

    @GetMapping("/connection-requests")
    public List<IncomingConnectionRequest> inbox(OAuth2AuthenticationToken auth) {
        return requests.inbox(identities.from(auth));
    }

    @PostMapping("/connection-requests/{senderKey}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(OAuth2AuthenticationToken auth, @PathVariable UUID senderKey) {
        requests.respond(identities.from(auth), senderKey, ACCEPTED);
    }

    @PostMapping("/connection-requests/{senderKey}/reject")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(OAuth2AuthenticationToken auth, @PathVariable UUID senderKey) {
        requests.respond(identities.from(auth), senderKey, REJECTED);
    }

    @PostMapping("/relationships/{key}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(OAuth2AuthenticationToken auth, @PathVariable UUID key, @PathVariable String action) {
        requests.close(identities.from(auth), key, action);
    }

    @GetMapping("/connections")
    public List<ConnectedDeveloper> connections(OAuth2AuthenticationToken auth) {
        return requests.connections(identities.from(auth));
    }
}
