package dev.devpartner.security;

import dev.devpartner.service.AccountLoginService;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.server.ResponseStatusException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Spring Security calls this handler after Google or GitHub confirms a login.
 * <p>Responsibility — Establish the verified owner or finish an explicit link without switching users.
 */
@Component
public class OAuthLoginSuccessHandler implements AuthenticationSuccessHandler {
    private final AccountLoginService accounts;
    private final LinkRequests links;
    private final LoginSessions sessions;
    private final OAuthIdentityMapper identities;
    private final String origin;

    public OAuthLoginSuccessHandler(AccountLoginService accounts, OAuthIdentityMapper identities,
                                    LinkRequests links, LoginSessions sessions,
                                    @Value("${app.origin}") String origin) {
        this.accounts = accounts;
        this.links = links;
        this.sessions = sessions;
        this.identities = identities;
        this.origin = origin;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        var token = (OAuth2AuthenticationToken) authentication;
        var verified = identities.from(token);
        var intent = LinkRequests.intent(request);
        if (intent != null) {
            try {
                if (!intent.valid() || !intent.expected().equals(verified.provider())) {
                    response.sendRedirect(origin + "/profile?link=failed");
                } else if (intent.verifyOwner()) {
                    if (!verified.loginKey().equals(intent.source())) {
                        response.sendRedirect(origin + "/profile?link=mismatch");
                        return;
                    }
                    response.sendRedirect(links.authorize(request, response, intent.next()));
                } else {
                    accounts.link(intent.owner(), intent.source(), verified);
                    response.sendRedirect(origin + "/profile?link=success");
                }
            } catch (DataIntegrityViolationException | ResponseStatusException error) {
                response.sendRedirect(origin + "/profile?link=conflict");
            }
            return;
        }
        String owner;
        try {
            owner = accounts.signIn(verified);
        } catch (DataIntegrityViolationException | ResponseStatusException conflict) {
            response.sendRedirect(origin + "/?signin=failed");
            return;
        }
        token.setDetails(new OAuthIdentityMapper.Owner(owner));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token);
        SecurityContextHolder.setContext(context);
        new HttpSessionSecurityContextRepository().saveContext(context, request, response);
        sessions.track(request.getSession(), verified.loginKey());
        response.sendRedirect(origin + "/");
    }
}
