package dev.devpartner.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;

/**
 * The OAuth session cookie belongs to the host where sign-in starts.
 * <p>Responsibility — Send local sign-ins to the configured callback host before Spring saves the session.
 */
public class OAuthLoopbackOriginFilter extends OncePerRequestFilter {
    private static final Set<String> LOOPBACK_HOSTS = Set.of("localhost", "127.0.0.1");
    private static final Set<String> SIGN_IN_PATHS = Set.of(
            "/oauth2/authorization/google", "/oauth2/authorization/github");

    private final URI origin;

    public OAuthLoopbackOriginFilter(String origin) {
        this.origin = URI.create(origin);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if ("GET".equals(request.getMethod()) && SIGN_IN_PATHS.contains(path)) {
            String requestedHost = request.getServerName().toLowerCase(Locale.ROOT);
            String callbackHost = origin.getHost().toLowerCase(Locale.ROOT);
            if (LOOPBACK_HOSTS.contains(requestedHost) && LOOPBACK_HOSTS.contains(callbackHost)
                    && !requestedHost.equals(callbackHost)) {
                response.sendRedirect(origin.resolve(path).toString());
                return;
            }
        }
        filterChain.doFilter(request, response);
    }
}
