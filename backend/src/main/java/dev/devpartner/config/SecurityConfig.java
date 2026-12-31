package dev.devpartner.config;

import dev.devpartner.security.OAuthLoginFailureHandler;
import dev.devpartner.security.OAuthLoginSuccessHandler;
import dev.devpartner.security.OAuthLoopbackOriginFilter;
import dev.devpartner.security.LinkRequests;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.oauth2.client.web.OAuth2LoginAuthenticationFilter;
import org.springframework.security.web.context.RequestAttributeSecurityContextRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestRedirectFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.logout.HttpStatusReturningLogoutSuccessHandler;
import org.springframework.util.StringUtils;

import java.util.ArrayList;

/**
 * Spring Security checks requests before they reach a controller.
 * <p>Responsibility — Set up Google and GitHub login, decide which requests need a signed-in user,
 * and handle logout.
 */
@Configuration
class SecurityConfig {
    @Bean
    ClientRegistrationRepository clients(
            @Value("${app.origin}") String origin,
            @Value("${GITHUB_CLIENT_ID:}") String githubId,
            @Value("${GITHUB_CLIENT_SECRET:}") String githubSecret,
            @Value("${GOOGLE_CLIENT_ID:}") String googleId,
            @Value("${GOOGLE_CLIENT_SECRET:}") String googleSecret) {
        var clients = new ArrayList<ClientRegistration>();
        var pkce = ClientRegistration.ClientSettings.builder().requireProofKey(true).build();
        String callback = origin + "/login/oauth2/code/{registrationId}";

        if (StringUtils.hasText(githubId) && StringUtils.hasText(githubSecret)) {
            clients.add(CommonOAuth2Provider.GITHUB.getBuilder("github")
                    .clientId(githubId).clientSecret(githubSecret).scope("read:user")
                    .redirectUri(callback).clientSettings(pkce).build());
        }
        if (StringUtils.hasText(googleId) && StringUtils.hasText(googleSecret)) {
            clients.add(CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId(googleId).clientSecret(googleSecret).scope("openid", "profile")
                    .redirectUri(callback).clientSettings(pkce).build());
        }
        // An unconfigured local installation must never authenticate a demo identity.
        if (clients.isEmpty()) {
            return registrationId -> null;
        }
        return new InMemoryClientRegistrationRepository(clients);
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, OAuthLoginSuccessHandler onLogin, OAuthLoginFailureHandler onFailure,
                                 LinkRequests links, @Value("${app.origin}") String origin) throws Exception {
        return http
                .addFilterBefore(new OAuthLoopbackOriginFilter(origin), OAuth2AuthorizationRequestRedirectFilter.class)
                .authorizeHttpRequests(routes -> routes
                        .requestMatchers("/api/session", "/oauth2/**", "/login/oauth2/**", "/error").permitAll()
                        .anyRequest().authenticated())
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .oauth2Login(oauth -> oauth
                        .loginPage(origin + "/")
                        .authorizationEndpoint(endpoint -> endpoint.authorizationRequestRepository(links))
                        .withObjectPostProcessor(new ObjectPostProcessor<OAuth2LoginAuthenticationFilter>() {
                            @Override
                            public <O extends OAuth2LoginAuthenticationFilter> O postProcess(O filter) {
                                // Only the ordinary login success handler may replace the session owner.
                                filter.setSecurityContextRepository(new RequestAttributeSecurityContextRepository());
                                return filter;
                            }
                        })
                        .successHandler(onLogin)
                        .failureHandler(onFailure))
                .logout(logout -> logout.logoutUrl("/api/logout")
                        .deleteCookies("DEVPARTNER_SESSION")
                        .logoutSuccessHandler(new HttpStatusReturningLogoutSuccessHandler(HttpStatus.NO_CONTENT)))
                .build();
    }
}
