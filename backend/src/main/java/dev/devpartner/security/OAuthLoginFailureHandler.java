package dev.devpartner.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

import javax.net.ssl.SSLException;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;

/**
 * Spring Security calls this handler when provider sign-in cannot finish.
 * <p>Responsibility — Give the login screen a safe reason to show and record a short diagnostic.
 */
@Component
public class OAuthLoginFailureHandler implements AuthenticationFailureHandler {
    private static final Logger LOGGER = LoggerFactory.getLogger(OAuthLoginFailureHandler.class);
    private static final Set<String> KNOWN_ERRORS = Set.of(
            "authorization_request_not_found", "invalid_state_parameter", "access_denied",
            "invalid_token_response", "invalid_id_token", "invalid_user_info_response", "invalid_nonce");

    private final String origin;

    public OAuthLoginFailureHandler(@Value("${app.origin}") String origin) {
        this.origin = origin;
    }

    @Override
    public void onAuthenticationFailure(HttpServletRequest request, HttpServletResponse response,
                                        AuthenticationException exception) throws IOException {
        String error = exception instanceof OAuth2AuthenticationException oauth
                ? oauth.getError().getErrorCode() : "unknown";
        String provider = switch (request.getRequestURI().substring(request.getContextPath().length())) {
            case "/login/oauth2/code/google", "/oauth2/authorization/google" -> "google";
            case "/login/oauth2/code/github", "/oauth2/authorization/github" -> "github";
            default -> "unknown";
        };
        LOGGER.info("OAuth sign-in failed for {} with code {} ({})", provider,
                KNOWN_ERRORS.contains(error) ? error : "unknown", diagnostic(exception));
        String result = switch (error) {
            case "authorization_request_not_found", "invalid_state_parameter" -> "session-expired";
            case "access_denied" -> "cancelled";
            default -> "failed";
        };
        response.sendRedirect(origin + (LinkRequests.intent(request) != null
                ? "/profile?link=failed" : "/?signin=" + result));
    }

    private static String diagnostic(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof JwtValidationException validation) {
                for (var problem : validation.getErrors()) {
                    String description = problem.getDescription();
                    if (description == null) continue;
                    if (description.contains("iss=")) return "issuer";
                    if (description.contains("aud=") || description.contains("azp=")) return "audience";
                    if (description.contains("iat=") || description.contains("exp=") || description.contains("expired")
                            || description.contains("before")) return "token-time";
                    if (description.contains("sub=")) return "subject";
                }
                return "token-claims";
            }
            if (cause instanceof SSLException) return "provider-tls";
            if (cause instanceof SocketTimeoutException) return "provider-timeout";
            if (cause instanceof UnknownHostException) return "provider-dns";
            if (cause instanceof RestClientResponseException http) return "provider-http-" + http.getStatusCode().value();
            if (cause instanceof BadJwtException jwt) {
                String description = jwt.getMessage().toLowerCase(Locale.ROOT);
                if (description.contains("no matching key")) return "signing-key-not-found";
                if (description.contains("signature")) return "token-signature";
                if (description.contains("type")) return "token-type";
                if (description.contains("algorithm")) return "token-algorithm";
                return "token-format";
            }
        }
        if (failure instanceof OAuth2AuthenticationException oauth) {
            String description = oauth.getError().getDescription();
            if (description != null && description.startsWith("Missing (required) ID Token")) return "missing-id-token";
        }
        return "callback";
    }
}
