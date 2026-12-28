package dev.devpartner.controller;

import dev.devpartner.dto.DeveloperMatch;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.dto.SessionResponse;
import dev.devpartner.dto.UpdateSkillsRequest;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ProfileService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * A controller receives requests from the frontend.
 * <p>Responsibility — Answer session requests and send skill edits and developer searches to
 * ProfileService for the signed-in user.
 */
@RestController
@RequestMapping("/api")
public class ProfileController {
    private final ProfileService profiles;
    private final OAuthIdentityMapper identities;
    private final Map<String, Boolean> providers;

    public ProfileController(ProfileService profiles, OAuthIdentityMapper identities,
                             ClientRegistrationRepository clients) {
        this.profiles = profiles;
        this.identities = identities;
        this.providers = Map.of("github", clients.findByRegistrationId("github") != null,
                "google", clients.findByRegistrationId("google") != null);
    }

    @GetMapping("/session")
    public SessionResponse session(OAuth2AuthenticationToken auth, CsrfToken csrf) {
        if (auth == null) {
            return new SessionResponse(providers, null, null);
        }
        var profile = profiles.currentProfile(identities.from(auth));
        return new SessionResponse(providers, profile, csrf.getToken());
    }

    @PutMapping("/me/skills")
    public ProfileResponse updateSkills(OAuth2AuthenticationToken auth, @RequestBody UpdateSkillsRequest request) {
        return profiles.updateSkills(identities.from(auth), request.skills());
    }

    @GetMapping("/me/matches")
    public List<DeveloperMatch> findMatches(OAuth2AuthenticationToken auth) {
        return profiles.findMatches(identities.from(auth));
    }
}
