package dev.devpartner.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Spring stores each OAuth request and its random state in the session.
 * <p>Responsibility — Keep intentional links separate from sign-in and check the original owner at both callbacks.
 */
@Component
public class LinkRequests implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {
    private static final String LINK = LinkRequests.class.getName();
    private final HttpSessionOAuth2AuthorizationRequestRepository saved = new HttpSessionOAuth2AuthorizationRequestRepository();
    private final DefaultOAuth2AuthorizationRequestResolver resolver;
    private final OAuthIdentityMapper mapper;

    public LinkRequests(ClientRegistrationRepository clients, OAuthIdentityMapper mapper) {
        this.mapper = mapper;
        resolver = new DefaultOAuth2AuthorizationRequestResolver(clients, "/oauth2/authorization");
    }

    /** A short-lived request. Responsibility — Verify the current login before accepting the new one. */
    public record Intent(String owner, String source, String target, boolean verifyOwner, Instant expiry)
            implements java.io.Serializable {
        public String expected() { return verifyOwner ? source.substring(0, source.indexOf(':')) : target; }
        public boolean valid() { return Instant.now().isBefore(expiry); }
        public Intent next() { return new Intent(owner, source, target, false, expiry); }
    }

    public String authorize(HttpServletRequest request, HttpServletResponse response, Intent intent) {
        var original = resolver.resolve(request, intent.expected());
        var auth = OAuth2AuthorizationRequest.from(original).attributes(a -> a.put(LINK, intent)).build();
        saved.saveAuthorizationRequest(auth, request, response);
        return auth.getAuthorizationRequestUri();
    }

    public static Intent intent(HttpServletRequest request) { return (Intent) request.getAttribute(LINK); }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        return saved.loadAuthorizationRequest(request);
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest auth, HttpServletRequest request, HttpServletResponse response) {
        saved.saveAuthorizationRequest(auth, request, response);
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request, HttpServletResponse response) {
        var auth = saved.removeAuthorizationRequest(request, response);
        if (auth == null) return null;
        Intent intent = auth.getAttribute(LINK);
        if (intent == null) return auth;
        request.setAttribute(LINK, intent);
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof OAuth2AuthenticationToken token)) return null;
        var current = mapper.from(token);
        if (!intent.valid() || !current.accountId().equals(intent.owner()) || !current.loginKey().equals(intent.source())
                || !request.getRequestURI().endsWith("/code/" + intent.expected())) return null;
        return auth;
    }
}
