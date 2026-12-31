package dev.devpartner.security;

import dev.devpartner.model.AccountIdentity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * Google and GitHub use different names for some of the same account details.
 * <p>Responsibility — Convert either provider's login details into an AccountIdentity that
 * ProfileService can use.
 */
@Component
public class OAuthIdentityMapper {
    public AccountIdentity from(OAuth2AuthenticationToken login) {
        var principal = login.getPrincipal();
        String provider = login.getAuthorizedClientRegistrationId();
        String username = principal.getAttribute("login");
        String name = principal.getAttribute("name");
        String avatar = principal.getAttribute("github".equals(provider) ? "avatar_url" : "picture");
        if (!StringUtils.hasText(name)) {
            name = StringUtils.hasText(username) ? username : "Developer";
        }
        // Spring resolves GitHub's id and Google's sub to the authenticated principal name.
        String owner = login.getDetails() instanceof Owner verified ? verified.accountId() : null;
        return new AccountIdentity(provider, login.getName(), name, username, avatar, principal.getAttribute("email"), owner);
    }

    /** A verified owner. Responsibility — Keep HTTP and WebSocket sessions on the same internal account. */
    public record Owner(String accountId) implements java.io.Serializable {}
}
