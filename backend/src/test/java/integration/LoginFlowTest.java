package integration;

import com.sun.net.httpserver.HttpServer;
import dev.devpartner.DevPartnerApi;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.ObjectMapper;

import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * This test follows a user from sign-in through saving skills and signing in again.
 * <p>Responsibility — Check that the login callback creates a session and that saved skills survive
 * an API restart.
 */
class LoginFlowTest {
    private static final String ID = "local-test-" + UUID.randomUUID();
    private static final String ACCOUNT = "github:" + ID;
    private static String providerUrl;

    /**
     * This test setup stands in for GitHub.
     * <p>Responsibility — Point Spring Security to the local test server so LoginFlowTest can run
     * without a real account.
     */
    static class LocalProvider {
        @Bean
        @Primary
        ClientRegistrationRepository testClient() {
            var github = CommonOAuth2Provider.GITHUB.getBuilder("github")
                    .clientId("fixture").clientSecret("fixture")
                    .authorizationUri(providerUrl + "/authorize")
                    .tokenUri(providerUrl + "/token")
                    .userInfoUri(providerUrl + "/user")
                    .build();
            return new InMemoryClientRegistrationRepository(github);
        }
    }

    @Test
    void signInSaveRestartAndReturn() throws Exception {
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providerUrl = "http://127.0.0.1:" + provider.getAddress().getPort();
        respond(provider, "/token", "{\"access_token\":\"fixture-token\",\"token_type\":\"Bearer\"}");
        respond(provider, "/user", "{\"id\":\"" + ID + "\",\"login\":\"sample\",\"name\":\"Test Student\"}");
        provider.start();
        try {
            try (var app = start()) {
                exercise(app, true);
            }
            try (var restarted = start()) {
                exercise(restarted, false);
            }
        } finally {
            provider.stop(0);
        }
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(DevPartnerApi.class, LocalProvider.class)
                .run("--server.port=0", "--spring.main.banner-mode=off", "--logging.level.root=WARN");
    }

    private void exercise(ConfigurableApplicationContext app, boolean firstVisit) throws Exception {
        var profiles = app.getBean(ProfileRepository.class);
        String base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
        boolean keepForRestart = false;
        try (var browser = HttpClient.newBuilder().cookieHandler(new CookieManager()).build()) {
            var begin = browser.send(HttpRequest.newBuilder(URI.create(base + "/oauth2/authorization/github")).build(),
                    HttpResponse.BodyHandlers.ofString());
            String redirect = begin.headers().firstValue("location").orElseThrow();
            assertThat(redirect).startsWith(providerUrl);
            var state = UriComponentsBuilder.fromUriString(redirect).build().getQueryParams().getFirst("state");
            URI callback = URI.create(base + "/login/oauth2/code/github?code=fixture&state=" + state);
            var login = browser.send(HttpRequest.newBuilder(callback).build(), HttpResponse.BodyHandlers.ofString());
            assertThat(login.headers().firstValue("location")).contains("http://127.0.0.1:5173/");
            var session = browser.send(HttpRequest.newBuilder(URI.create(base + "/api/session")).build(),
                    HttpResponse.BodyHandlers.ofString());
            var body = new ObjectMapper().readTree(session.body());
            assertThat(body.at("/user/name").asString()).isEqualTo("Test Student");
            assertThat(profiles.findById(ACCOUNT).orElseThrow().getDisplayName()).isEqualTo("Test Student");
            String skills = "[\"Java\",\"JavaScript\"]";
            if (firstVisit) {
                assertThat(body.at("/user/skills").size()).isZero();
                // Save, swap two existing values, then confirm the order after a new login.
                for (String ordered : new String[]{"[\"JavaScript\",\"Java\"]", skills}) {
                    var save = HttpRequest.newBuilder(URI.create(base + "/api/me/skills"))
                            .header("X-CSRF-TOKEN", body.get("csrfToken").asString())
                            .header("Content-Type", "application/json")
                            .PUT(HttpRequest.BodyPublishers.ofString("{\"skills\":" + ordered + "}")).build();
                    var response = browser.send(save, HttpResponse.BodyHandlers.ofString());
                    assertThat(response.statusCode()).isEqualTo(200);
                    assertThat(new ObjectMapper().readTree(response.body()).get("skills").toString()).isEqualTo(ordered);
                }
                keepForRestart = true;
            } else {
                assertThat(body.at("/user/skills").toString()).isEqualTo(skills);
            }
        } finally {
            if (!keepForRestart) profiles.deleteById(ACCOUNT);
        }
    }

    private static void respond(HttpServer server, String path, String json) {
        server.createContext(path, exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }
}
