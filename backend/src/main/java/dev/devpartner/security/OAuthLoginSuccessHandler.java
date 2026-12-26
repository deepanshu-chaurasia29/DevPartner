package dev.devpartner.security;

import dev.devpartner.service.ProfileService;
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
 * <p>Responsibility — Ask ProfileService to create or refresh the profile, then send the browser
 * back to the frontend.
 */
@Component
public class OAuthLoginSuccessHandler implements AuthenticationSuccessHandler {
    private final ProfileService profiles;
    private final OAuthIdentityMapper identities;
    private final String origin;

    public OAuthLoginSuccessHandler(ProfileService profiles, OAuthIdentityMapper identities,
                                    @Value("${app.origin}") String origin) {
        this.profiles = profiles;
        this.identities = identities;
        this.origin = origin;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        profiles.signIn(identities.from((OAuth2AuthenticationToken) authentication));
        response.sendRedirect(origin + "/");
    }
}
