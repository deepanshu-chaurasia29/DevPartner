package dev.devpartner.controller;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.DiscoveryPage;
import dev.devpartner.dto.DiscoveryQuery;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.DiscoveryService;
import dev.devpartner.service.FeedbackService;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * This controller serves the signed-in Discover workspace.
 * <p>Responsibility — Resolve the OAuth owner before sending a search or a private choice to the services.
 */
@RestController
@RequestMapping("/api/me/discovery")
@RequiredArgsConstructor
public class DiscoveryController {
    private final OAuthIdentityMapper identities;
    private final DiscoveryService discovery;
    private final FeedbackService feedback;

    @PostMapping
    public DiscoveryPage search(OAuth2AuthenticationToken auth, @RequestBody DiscoveryQuery query) {
        return discovery.search(identities.from(auth).accountId(),query);
    }

    @PostMapping("/impressions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void impressions(OAuth2AuthenticationToken auth, @RequestBody java.util.List<UUID> keys) {
        feedback.impressions(identities.from(auth).accountId(), keys);
    }

    @PostMapping("/{key}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void respond(OAuth2AuthenticationToken auth, @PathVariable UUID key, @PathVariable String action) {
        feedback.apply(identities.from(auth).accountId(),key,action);
    }

    @GetMapping("/{key}/worked")
    public boolean worked(OAuth2AuthenticationToken auth, @PathVariable UUID key) {
        return feedback.worked(identities.from(auth).accountId(),key);
    }
}
