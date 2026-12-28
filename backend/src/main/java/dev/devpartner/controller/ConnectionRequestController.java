package dev.devpartner.controller;

import dev.devpartner.dto.ConnectedDeveloper;
import dev.devpartner.dto.IncomingConnectionRequest;
import dev.devpartner.dto.SendConnectionRequest;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ConnectionRequestService;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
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
 * <p>Responsibility — Send or resolve a request and read the signed-in account's lists.
 */
@RestController
@RequestMapping("/api/me")
public class ConnectionRequestController {
    private final ConnectionRequestService requests;
    private final OAuthIdentityMapper identities;

    public ConnectionRequestController(ConnectionRequestService requests, OAuthIdentityMapper identities) {
        this.requests = requests;
        this.identities = identities;
    }

    @PostMapping("/connection-requests")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(OAuth2AuthenticationToken auth, @RequestBody SendConnectionRequest request) {
        requests.send(identities.from(auth), request.recipientKey());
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

    @GetMapping("/connections")
    public List<ConnectedDeveloper> connections(OAuth2AuthenticationToken auth) {
        return requests.connections(identities.from(auth));
    }
}
