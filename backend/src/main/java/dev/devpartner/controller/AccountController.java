package dev.devpartner.controller;

import lombok.RequiredArgsConstructor;
import dev.devpartner.security.LinkRequests;
import dev.devpartner.security.LoginSessions;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.AccountLoginService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

/**
 * These endpoints are available only to the signed-in account.
 * <p>Responsibility — Begin an intentional link or disconnect a confirmed login and revoke its sessions.
 */
@RestController
@RequestMapping("/api/me/accounts")
@RequiredArgsConstructor
public class AccountController {
    private final AccountLoginService accounts;
    private final LoginSessions sessions;
    private final LinkRequests links;
    private final OAuthIdentityMapper identities;
    private final ClientRegistrationRepository clients;

    @PostMapping("/{provider}/link")
    public Map<String,String> start(@PathVariable String provider, OAuth2AuthenticationToken token,
                                    HttpServletRequest request, HttpServletResponse response) {
        var user = identities.from(token);
        var providers = accounts.providers(user.accountId());
        if (!Set.of("google","github").contains(provider) || clients.findByRegistrationId(provider) == null
                || !providers.contains(user.provider()) || providers.contains(provider)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        var intent = new LinkRequests.Intent(user.accountId(), user.loginKey(), provider, true, Instant.now().plusSeconds(600));
        return Map.of("url", links.authorize(request, response, intent));
    }

    @PostMapping("/{provider}/disconnect")
    public Map<String,Boolean> disconnect(@PathVariable String provider, OAuth2AuthenticationToken token,
                                          @RequestBody Map<String,Boolean> confirmation) {
        var user = identities.from(token);
        var key = accounts.disconnect(user, provider, Boolean.TRUE.equals(confirmation.get("confirmed")));
        sessions.revoke(key);
        return Map.of("signedOut", key.equals(user.loginKey()));
    }
}
