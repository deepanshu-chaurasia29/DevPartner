package dev.devpartner.controller;

import dev.devpartner.dto.DeveloperMatch;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.dto.SessionResponse;
import dev.devpartner.dto.UpdateSkillsRequest;
import dev.devpartner.dto.UpdateProfileRequest;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ProfileEditorService;
import dev.devpartner.service.AccountLoginService;
import dev.devpartner.service.ProfileService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A controller receives requests from the frontend.
 * <p>Responsibility — Pass profile edits, photo requests, skills and searches to the right service.
 * Get the owner of each edit from the signed-in session.
 */
@RestController
@RequestMapping("/api")
public class ProfileController {
    private final ProfileService profiles;
    private final ProfileEditorService editor;
    private final AccountLoginService accounts;
    private final OAuthIdentityMapper identities;
    private final Map<String, Boolean> providers;

    public ProfileController(ProfileService profiles, ProfileEditorService editor, OAuthIdentityMapper identities,
                             ClientRegistrationRepository clients, AccountLoginService accounts) {
        this.accounts = accounts;
        this.profiles = profiles;
        this.editor = editor;
        this.identities = identities;
        this.providers = Map.of("github", clients.findByRegistrationId("github") != null,
                "google", clients.findByRegistrationId("google") != null);
    }

    @GetMapping("/session")
    public SessionResponse session(OAuth2AuthenticationToken auth, CsrfToken csrf) {
        if (auth == null) {
            return new SessionResponse(providers, null, null, List.of(), null);
        }
        var owner = identities.from(auth);
        var profile = profiles.currentProfile(owner);
        return new SessionResponse(providers, profile, csrf.getToken(), accounts.providers(owner.accountId()), owner.provider());
    }

    @PutMapping("/me/profile")
    public ProfileResponse editProfile(OAuth2AuthenticationToken auth, @RequestBody UpdateProfileRequest request) {
        return editor.update(identities.from(auth), request);
    }

    @GetMapping(value = "/photos/{profileId}", produces = MediaType.IMAGE_JPEG_VALUE)
    public byte[] photo(@PathVariable UUID profileId, OAuth2AuthenticationToken auth) {
        return editor.photo(profileId, identities.from(auth).accountId());
    }

    @PutMapping("/me/skills")
    public ProfileResponse updateSkills(OAuth2AuthenticationToken auth, @RequestBody UpdateSkillsRequest request) {
        return profiles.updateSkills(identities.from(auth), request.skills(), request.originalSkills());
    }

    @GetMapping("/me/matches")
    public ResponseEntity<List<DeveloperMatch>> findMatches(OAuth2AuthenticationToken auth,
                                                             @RequestParam(defaultValue = "0") int page) {
        var matches = profiles.findMatches(identities.from(auth), page);
        return ResponseEntity.ok().header("X-Has-Next", Boolean.toString(matches.hasNext()))
                .body(matches.getContent());
    }
}
