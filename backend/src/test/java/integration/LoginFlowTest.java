package integration;

import com.sun.net.httpserver.HttpServer;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import dev.devpartner.DevPartnerApi;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.repo.ChatMessageRepository;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.security.config.oauth2.client.CommonOAuth2Provider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.databind.ObjectMapper;

import java.net.CookieManager;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * These tests run the login callbacks with local Google and GitHub fixtures.
 * <p>Responsibility — Verify sign-in, saved skills, private connection updates, chat and voice signaling.
 */
class LoginFlowTest {
    private static final String ID = "local-test-" + UUID.randomUUID();
    private static final String ACCOUNT = "github:" + ID;
    private static String providerUrl;

    /**
     * These registrations point at the local provider fixtures.
     * <p>Responsibility — Run Spring Security's GitHub and Google callbacks using local endpoints.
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
            var google = CommonOAuth2Provider.GOOGLE.getBuilder("google")
                    .clientId("google-fixture").clientSecret("fixture").scope("openid", "profile")
                    .authorizationUri(providerUrl + "/google/authorize")
                    .tokenUri(providerUrl + "/google/token")
                    .issuerUri(providerUrl)
                    .jwkSetUri(providerUrl + "/google/keys")
                    .userInfoUri(providerUrl + "/google/user")
                    .build();
            return new InMemoryClientRegistrationRepository(github, google);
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

    @Test
    void googleCallbackVerifiesTheIdTokenAndCreatesASession() throws Exception {
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providerUrl = "http://127.0.0.1:" + provider.getAddress().getPort();
        String subject = "local-google-" + UUID.randomUUID();
        String displayName = "Google sign-in fixture";
        var json = new ObjectMapper();
        var signingKey = new RSAKeyGenerator(2048).keyID("fixture-key").generate();
        respond(provider, "/google/keys", new JWKSet(signingKey.toPublicJWK()).toString());
        respond(provider, "/google/user", json.writeValueAsString(Map.of("sub", subject, "name", displayName)));
        provider.start();

        try (var app = start(); var browser = HttpClient.newBuilder().cookieHandler(new CookieManager()).build()) {
            var profiles = app.getBean(ProfileRepository.class);
            String base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
            try {
                var begin = browser.send(HttpRequest.newBuilder(URI.create(base + "/oauth2/authorization/google")).build(),
                        HttpResponse.BodyHandlers.discarding());
                String redirect = begin.headers().firstValue("location").orElseThrow();
                assertThat(redirect).startsWith(providerUrl + "/google/authorize");
                var parameters = UriComponentsBuilder.fromUriString(redirect).build().getQueryParams();
                String nonce = parameters.getFirst("nonce");
                assertThat(nonce).isNotBlank();
                var token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                        .type(JOSEObjectType.JWT).keyID(signingKey.getKeyID()).build(),
                        new JWTClaimsSet.Builder().issuer(providerUrl).subject(subject).audience("google-fixture")
                                .issueTime(Date.from(Instant.now())).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                                .claim("nonce", nonce).claim("name", displayName).build());
                token.sign(new RSASSASigner(signingKey));
                respond(provider, "/google/token", json.writeValueAsString(Map.of(
                        "access_token", "fixture-token", "token_type", "Bearer", "id_token", token.serialize())));

                var callback = URI.create(base + "/login/oauth2/code/google?code=fixture&state=" + parameters.getFirst("state"));
                var login = browser.send(HttpRequest.newBuilder(callback).build(), HttpResponse.BodyHandlers.discarding());
                assertThat(login.headers().firstValue("location")).contains("http://127.0.0.1:5173/");
                var session = browser.send(HttpRequest.newBuilder(URI.create(base + "/api/session")).build(),
                        HttpResponse.BodyHandlers.ofString());
                var body = json.readTree(session.body());
                assertThat(body.at("/user/provider").asString()).isEqualTo("google");
                assertThat(body.at("/user/name").asString()).isEqualTo(displayName);
                assertThat(profiles.findById("google:" + subject).orElseThrow().getDisplayName()).isEqualTo(displayName);
            } finally {
                profiles.deleteById("google:" + subject);
            }
        } finally {
            provider.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"accept", "reject"})
    void privateConnectionUpdatesFollowEachCommittedChangeOnce(String decision) throws Exception {
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providerUrl = "http://127.0.0.1:" + provider.getAddress().getPort();
        var subject = new AtomicReference<String>();
        String first = "invite-test-" + UUID.randomUUID();
        String second = "invite-test-" + UUID.randomUUID();
        String outsider = "invite-test-" + UUID.randomUUID();
        var names = Map.of(first, "Alice", second, "Bob", outsider, "Observer");
        respond(provider, "/token", "{\"access_token\":\"fixture-token\",\"token_type\":\"Bearer\"}");
        respond(provider, "/user", () -> new ObjectMapper().writeValueAsString(Map.of(
                "id", subject.get(), "login", names.get(subject.get()))));
        provider.start();
        var stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setDefaultHeartbeat(new long[]{0, 0});
        try (var app = start()) {
            String base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
            var profiles = app.getBean(ProfileRepository.class);
            var connections = app.getBean(ConnectionRequestRepository.class);
            try (var alice = loginFixture(base, subject, first); var bob = loginFixture(base, subject, second);
                 var other = loginFixture(base, subject, outsider)) {
                var sender = profiles.findById("github:" + first).orElseThrow();
                var recipient = profiles.findById("github:" + second).orElseThrow();
                var aliceSocket = connectChat(stomp, alice);
                var bobSocket = connectChat(stomp, bob);
                var otherSocket = connectChat(stomp, other);
                var aliceUpdates = listenForConnections(aliceSocket);
                var bobUpdates = listenForConnections(bobSocket);
                var secondTab = connectChat(stomp, bob);
                var secondTabUpdates = listenForConnections(secondTab);
                var otherUpdates = listenForConnections(otherSocket);
                var inbox = "/api/me/connection-requests";
                var invite = new ObjectMapper().writeValueAsString(Map.of("recipientKey", recipient.getPublicId()));
                assertThat(alice.post(inbox, invite)).isEqualTo(409);
                assertThat(bobUpdates.poll(200, TimeUnit.MILLISECONDS)).isNull();

                var skills = List.of("InviteJava", "InviteSQL", "InviteGit", "InviteReact", "InviteDocker");
                sender.replaceSkills(skills);
                recipient.replaceSkills(skills);
                profiles.saveAll(List.of(sender, recipient));
                assertThat(alice.post(inbox, invite)).isEqualTo(204);
                assertConnectionUpdate(bobUpdates, "PENDING", true, "Alice", sender.getPublicId());
                assertConnectionUpdate(secondTabUpdates, "PENDING", true, "Alice", sender.getPublicId());
                assertConnectionUpdate(aliceUpdates, "PENDING", false, "Bob", recipient.getPublicId());
                assertThat(bob.get(inbox).body()).contains(sender.getPublicId().toString());
                assertThat(alice.post(inbox, invite)).isEqualTo(204);

                // Recover the pending request after changing sockets, without replaying a live event.
                bobSocket.session().disconnect();
                var reconnected = connectChat(stomp, bob);
                var following = listenForConnections(reconnected);
                assertThat(bob.get(inbox).body()).contains(sender.getPublicId().toString());
                var path = inbox + "/" + sender.getPublicId() + "/" + decision;
                assertThat(other.post(path, "")).isEqualTo(404);
                assertThat(bob.post(path, "")).isEqualTo(204);
                String status = decision.equals("accept") ? "ACCEPTED" : "REJECTED";
                assertConnectionUpdate(aliceUpdates, status, false, "Bob", recipient.getPublicId());
                assertConnectionUpdate(following, status, true, "Alice", sender.getPublicId());
                assertConnectionUpdate(secondTabUpdates, status, true, "Alice", sender.getPublicId());
                assertThat(bob.get(inbox).body()).isEqualTo("[]");
                assertThat(alice.get("/api/me/connections").body().contains(recipient.getPublicId().toString()))
                        .isEqualTo(decision.equals("accept"));
                assertThat(bob.post(path, "")).isEqualTo(204);
                assertThat(aliceUpdates.poll(200, TimeUnit.MILLISECONDS)).isNull();
                assertThat(following.poll(200, TimeUnit.MILLISECONDS)).isNull();
                assertThat(secondTabUpdates.poll(200, TimeUnit.MILLISECONDS)).isNull();
                assertThat(otherUpdates.poll(200, TimeUnit.MILLISECONDS)).isNull();
                assertThat(bob.logout().statusCode()).isEqualTo(204);
                reconnected.closed().get(5, TimeUnit.SECONDS);
                secondTab.closed().get(5, TimeUnit.SECONDS);
                assertThat(bob.get("/ws/chat").statusCode()).isEqualTo(401);
                aliceSocket.session().disconnect();
                otherSocket.session().disconnect();
            } finally {
                connections.findBySender_AccountIdAndRecipient_AccountId("github:" + first, "github:" + second)
                        .ifPresent(connections::delete);
                profiles.deleteAllById(List.of("github:" + first, "github:" + second, "github:" + outsider));
            }
        } finally {
            stomp.stop();
            provider.stop(0);
        }
    }

    private static BlockingQueue<String> listenForConnections(FixtureSocket socket) throws Exception {
        var updates = subscribe(socket.session(), "/user/queue/connections");
        assertThat(subscribe(socket.session(), "/app/connections.ready").poll(5, TimeUnit.SECONDS)).isEqualTo("ready");
        return updates;
    }

    private static void assertConnectionUpdate(BlockingQueue<String> updates, String status, boolean incoming,
                                               String name, UUID developerKey) throws Exception {
        var frame = updates.poll(5, TimeUnit.SECONDS);
        assertThat(frame).as("Private update for %s", status).isNotNull().doesNotContain("github:", "accountId");
        var json = new ObjectMapper();
        assertThat(json.readTree(frame)).isEqualTo(json.valueToTree(Map.of(
                "status", status, "incoming", incoming, "name", name, "developerKey", developerKey.toString())));
    }

    @Test
    void chatRequiresAcceptanceAndDeliversSavedMessagesToBothPrivateQueues() throws Exception {
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providerUrl = "http://127.0.0.1:" + provider.getAddress().getPort();
        var subject = new AtomicReference<String>();
        respond(provider, "/token", "{\"access_token\":\"fixture-token\",\"token_type\":\"Bearer\"}");
        respond(provider, "/user", () -> "{\"id\":\"" + subject.get() + "\",\"login\":\"chat-fixture\"}");
        provider.start();
        String first = "chat-test-" + UUID.randomUUID();
        String second = "chat-test-" + UUID.randomUUID();
        String outsider = "chat-test-" + UUID.randomUUID();
        UUID firstSend = UUID.randomUUID();
        UUID reply = UUID.randomUUID();
        var json = new ObjectMapper();
        var stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setDefaultHeartbeat(new long[]{0, 0});
        try (var app = start()) {
            String base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
            var profiles = app.getBean(ProfileRepository.class);
            var connections = app.getBean(ConnectionRequestRepository.class);
            var savedMessages = app.getBean(ChatMessageRepository.class);
            try (var alice = loginFixture(base, subject, first); var bob = loginFixture(base, subject, second);
                 var other = loginFixture(base, subject, outsider)) {
                var sender = profiles.findById("github:" + first).orElseThrow();
                var recipient = profiles.findById("github:" + second).orElseThrow();
                var invitation = connections.save(new ConnectionRequest(sender, recipient));
                String aliceHistory = "/api/me/connections/" + recipient.getPublicId() + "/messages";
                String bobHistory = "/api/me/connections/" + sender.getPublicId() + "/messages";
                String payload = json.writeValueAsString(Map.of("recipientKey", recipient.getPublicId(),
                        "clientMessageId", firstSend, "body", "Hello from Alice"));

                var aliceSocket = connectChat(stomp, alice);
                var bobSocket = connectChat(stomp, bob);
                var otherSocket = connectChat(stomp, other);
                var aliceMessages = subscribe(aliceSocket.session(), "/user/queue/chat");
                var aliceErrors = subscribe(aliceSocket.session(), "/user/queue/chat-errors");
                var bobMessages = subscribe(bobSocket.session(), "/user/queue/chat");
                var secondTab = connectChat(stomp, bob);
                var secondTabMessages = subscribe(secondTab.session(), "/user/queue/chat");
                awaitReady(secondTab.session());
                var otherMessages = subscribe(otherSocket.session(), "/user/queue/chat");
                awaitReady(aliceSocket.session());
                awaitReady(bobSocket.session());
                awaitReady(otherSocket.session());
                assertThat(alice.get(aliceHistory).statusCode()).isEqualTo(403);
                sendChat(aliceSocket.session(), payload);
                assertThat(aliceErrors.poll(5, TimeUnit.SECONDS)).contains("after a connection request is accepted");
                assertThat(savedMessages.findBySender_AccountIdAndClientMessageId(sender.getAccountId(), firstSend)).isEmpty();

                invitation.resolve(ConnectionRequest.Status.ACCEPTED);
                connections.save(invitation);
                assertThat(other.get(bobHistory).statusCode()).isEqualTo(403);
                sendChat(aliceSocket.session(), payload);
                var delivered = bobMessages.poll(5, TimeUnit.SECONDS);
                assertThat(delivered).contains("Hello from Alice").doesNotContain(sender.getAccountId());
                assertThat(secondTabMessages.poll(5, TimeUnit.SECONDS)).isEqualTo(delivered);
                assertThat(aliceMessages.poll(5, TimeUnit.SECONDS)).isEqualTo(delivered);
                sendChat(aliceSocket.session(), payload);
                assertThat(aliceMessages.poll(5, TimeUnit.SECONDS)).isEqualTo(delivered);
                assertThat(bobMessages.poll(250, TimeUnit.MILLISECONDS)).isNull();
                assertThat(secondTabMessages.poll(250, TimeUnit.MILLISECONDS)).isNull();
                assertThat(otherMessages.poll(250, TimeUnit.MILLISECONDS)).isNull();

                sendChat(bobSocket.session(), json.writeValueAsString(Map.of(
                        "recipientKey", sender.getPublicId(), "clientMessageId", reply, "body", "Hello from Bob")));
                assertThat(aliceMessages.poll(5, TimeUnit.SECONDS)).contains("Hello from Bob");
                assertThat(bobMessages.poll(5, TimeUnit.SECONDS)).contains("Hello from Bob");
                assertThat(secondTabMessages.poll(5, TimeUnit.SECONDS)).contains("Hello from Bob");
                secondTab.session().disconnect();
                var history = json.readTree(bob.get(bobHistory).body()).path("messages");
                assertThat(history.size()).isEqualTo(2);
                assertThat(history.get(0).path("body").asString()).isEqualTo("Hello from Alice");

                assertThat(alice.logout().statusCode()).isEqualTo(204);
                aliceSocket.closed().get(5, TimeUnit.SECONDS);
                assertThat(alice.get(aliceHistory).statusCode()).isEqualTo(401);
                bobSocket.session().disconnect();
                otherSocket.session().disconnect();
            } finally {
                savedMessages.findBySender_AccountIdAndClientMessageId("github:" + first, firstSend)
                        .ifPresent(savedMessages::delete);
                savedMessages.findBySender_AccountIdAndClientMessageId("github:" + second, reply)
                        .ifPresent(savedMessages::delete);
                connections.findBySender_AccountIdAndRecipient_AccountId("github:" + first, "github:" + second)
                        .ifPresent(connections::delete);
                profiles.deleteById("github:" + first);
                profiles.deleteById("github:" + second);
                profiles.deleteById("github:" + outsider);
            }
        } finally {
            stomp.stop();
            provider.stop(0);
        }
    }

    @Test
    void voiceRequiresAnAcceptedConnectionAndStaysOnTheAnsweringTab() throws Exception {
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        providerUrl = "http://127.0.0.1:" + provider.getAddress().getPort();
        var subject = new AtomicReference<String>();
        respond(provider, "/token", "{\"access_token\":\"fixture-token\",\"token_type\":\"Bearer\"}");
        respond(provider, "/user", () -> "{\"id\":\"" + subject.get() + "\",\"login\":\"voice-fixture\"}");
        provider.start();
        String first = "voice-test-" + UUID.randomUUID();
        String second = "voice-test-" + UUID.randomUUID();
        String outsider = "voice-test-" + UUID.randomUUID();
        String sharedSecret = "test-only-relay-secret-for-voice-fixtures";
        var json = new ObjectMapper();
        var stomp = new WebSocketStompClient(new StandardWebSocketClient());
        stomp.setDefaultHeartbeat(new long[]{0, 0});
        try (var app = new SpringApplicationBuilder(DevPartnerApi.class, LocalProvider.class)
                .run("--server.port=0", "--spring.main.banner-mode=off", "--logging.level.root=WARN",
                        "--app.voice.turn-urls=turn:relay.example.test:3478?transport=udp",
                        "--app.voice.turn-secret=" + sharedSecret)) {
            String base = "http://127.0.0.1:" + app.getEnvironment().getRequiredProperty("local.server.port");
            var profiles = app.getBean(ProfileRepository.class);
            var connections = app.getBean(ConnectionRequestRepository.class);
            try (var alice = loginFixture(base, subject, first); var bob = loginFixture(base, subject, second);
                 var other = loginFixture(base, subject, outsider)) {
                var sender = profiles.findById("github:" + first).orElseThrow();
                var recipient = profiles.findById("github:" + second).orElseThrow();
                var invitation = connections.save(new ConnectionRequest(sender, recipient));
                var caller = connectChat(stomp, alice);
                var callee = connectChat(stomp, bob);
                var spareTab = connectChat(stomp, bob);
                var stranger = connectChat(stomp, other);
                var callerEvents = listenForVoice(caller);
                var calleeEvents = listenForVoice(callee);
                var spareEvents = listenForVoice(spareTab);
                var strangerEvents = listenForVoice(stranger);

                UUID callId = UUID.randomUUID();
                var invite = Map.of("action", "INVITE", "callId", callId, "recipientKey", recipient.getPublicId());
                String icePath = "/api/me/voice/" + callId + "/ice";
                sendVoice(caller, invite);
                assertVoice(callerEvents, callId, "ERROR", "CONNECTION_REQUIRED");
                invitation.resolve(ConnectionRequest.Status.ACCEPTED);
                connections.save(invitation);

                sendVoice(caller, invite);
                assertVoice(callerEvents, callId, "RINGING", null);
                assertVoice(calleeEvents, callId, "INCOMING", null);
                assertVoice(spareEvents, callId, "INCOMING", null);
                assertThat(alice.get(icePath).statusCode()).isEqualTo(403);
                var accept = Map.of("action", "ACCEPT", "callId", callId);
                sendVoice(stranger, accept);
                assertVoice(strangerEvents, callId, "ERROR", "UNAVAILABLE");
                assertThat(other.get(icePath).statusCode()).isEqualTo(403);

                sendVoice(callee, accept);
                assertVoice(callerEvents, callId, "ACCEPTED", null);
                assertVoice(calleeEvents, callId, "ACCEPTED", null);
                assertVoice(spareEvents, callId, "ENDED", "ANSWERED_ELSEWHERE");
                assertThat(other.get(icePath).statusCode()).isEqualTo(403);
                var callerIce = alice.get(icePath);
                assertThat(callerIce.statusCode()).isEqualTo(200);
                assertThat(callerIce.headers().firstValue("Cache-Control")).contains("no-store");
                assertThat(callerIce.body()).doesNotContain(sharedSecret);
                var callerTurn = json.readTree(callerIce.body()).path("iceServers").get(0);
                var calleeIce = bob.get(icePath);
                assertThat(calleeIce.statusCode()).isEqualTo(200);
                var calleeTurn = json.readTree(calleeIce.body()).path("iceServers").get(0);
                assertThat(callerTurn.path("urls").get(0).asString()).isEqualTo("turn:relay.example.test:3478?transport=udp");
                assertThat(callerTurn.path("credential").asString()).isNotBlank();
                assertThat(callerTurn.path("username").asString()).endsWith(":" + sender.getPublicId());
                assertThat(calleeTurn.path("username").asString()).endsWith(":" + recipient.getPublicId());

                String offer = "v=0\r\nfixture-offer";
                sendVoice(caller, Map.of("action", "OFFER", "callId", callId, "sdp", offer));
                assertThat(assertVoice(calleeEvents, callId, "OFFER", null).path("sdp").asString()).isEqualTo(offer);
                String answer = "v=0\r\nfixture-answer";
                sendVoice(callee, Map.of("action", "ANSWER", "callId", callId, "sdp", answer));
                assertThat(assertVoice(callerEvents, callId, "ANSWER", null).path("sdp").asString()).isEqualTo(answer);
                String candidate = "candidate:0 1 UDP 1 192.0.2.1 10000 typ host";
                sendVoice(callee, Map.of("action", "ICE", "callId", callId, "candidate", Map.of("candidate", candidate)));
                assertThat(assertVoice(callerEvents, callId, "ICE", null).path("candidate").path("candidate").asString())
                        .isEqualTo(candidate);
                assertThat(spareEvents.poll(250, TimeUnit.MILLISECONDS)).isNull();
                assertThat(strangerEvents.poll(250, TimeUnit.MILLISECONDS)).isNull();

                sendVoice(caller, Map.of("action", "HANG_UP", "callId", callId));
                assertVoice(callerEvents, callId, "ENDED", "HUNG_UP");
                assertVoice(calleeEvents, callId, "ENDED", "HUNG_UP");
                assertThat(alice.get(icePath).statusCode()).isEqualTo(403);

                sendVoice(caller, invite);
                assertVoice(callerEvents, callId, "RINGING", null);
                assertVoice(calleeEvents, callId, "INCOMING", null);
                assertVoice(spareEvents, callId, "INCOMING", null);
                sendVoice(callee, Map.of("action", "DECLINE", "callId", callId));
                assertVoice(callerEvents, callId, "ENDED", "DECLINED");
                assertVoice(calleeEvents, callId, "ENDED", "DECLINED");
                assertVoice(spareEvents, callId, "ENDED", "DECLINED");

                sendVoice(caller, invite);
                assertVoice(callerEvents, callId, "RINGING", null);
                assertVoice(calleeEvents, callId, "INCOMING", null);
                assertVoice(spareEvents, callId, "INCOMING", null);
                sendVoice(callee, accept);
                assertVoice(callerEvents, callId, "ACCEPTED", null);
                assertVoice(calleeEvents, callId, "ACCEPTED", null);
                assertVoice(spareEvents, callId, "ENDED", "ANSWERED_ELSEWHERE");
                assertThat(alice.logout().statusCode()).isEqualTo(204);
                caller.closed().get(5, TimeUnit.SECONDS);
                assertVoice(calleeEvents, callId, "ENDED", "DISCONNECTED");
                callee.session().disconnect();
                spareTab.session().disconnect();
                stranger.session().disconnect();
            } finally {
                connections.findBySender_AccountIdAndRecipient_AccountId("github:" + first, "github:" + second)
                        .ifPresent(connections::delete);
                profiles.deleteById("github:" + first);
                profiles.deleteById("github:" + second);
                profiles.deleteById("github:" + outsider);
            }
        } finally {
            stomp.stop();
            provider.stop(0);
        }
    }

    private static BlockingQueue<String> listenForVoice(FixtureSocket socket) throws Exception {
        var events = subscribe(socket.session(), "/user/queue/voice");
        assertThat(subscribe(socket.session(), "/app/voice.ready").poll(5, TimeUnit.SECONDS)).isEqualTo("ready");
        return events;
    }

    private static void sendVoice(FixtureSocket socket, Map<String, ?> payload) {
        sendJson(socket.session(), "/app/voice.signal", new ObjectMapper().writeValueAsString(payload));
    }

    private static tools.jackson.databind.JsonNode assertVoice(BlockingQueue<String> frames, UUID callId,
                                                               String type, String reason) throws Exception {
        var frame = frames.poll(5, TimeUnit.SECONDS);
        assertThat(frame).as("Voice event %s for %s", type, callId).isNotNull();
        var event = new ObjectMapper().readTree(frame);
        assertThat(event.path("callId").asString()).isEqualTo(callId.toString());
        assertThat(event.path("type").asString()).isEqualTo(type);
        if (reason != null) assertThat(event.path("reason").asString()).isEqualTo(reason);
        return event;
    }

    private static FixtureBrowser loginFixture(String base, AtomicReference<String> subject, String account) throws Exception {
        var cookies = new CookieManager();
        var browser = HttpClient.newBuilder().cookieHandler(cookies).build();
        try {
            subject.set(account);
            var start = browser.send(HttpRequest.newBuilder(URI.create(base + "/oauth2/authorization/github")).build(),
                    HttpResponse.BodyHandlers.discarding());
            var query = UriComponentsBuilder.fromUriString(start.headers().firstValue("location").orElseThrow())
                    .build().getQueryParams();
            var callback = URI.create(base + "/login/oauth2/code/github?code=fixture&state=" + query.getFirst("state"));
            var login = browser.send(HttpRequest.newBuilder(callback).build(), HttpResponse.BodyHandlers.discarding());
            assertThat(login.headers().firstValue("location")).contains("http://127.0.0.1:5173/");
            var session = browser.send(HttpRequest.newBuilder(URI.create(base + "/api/session")).build(),
                    HttpResponse.BodyHandlers.ofString());
            String csrf = new ObjectMapper().readTree(session.body()).path("csrfToken").asString();
            assertThat(csrf).isNotBlank();
            return new FixtureBrowser(browser, cookies, base, csrf);
        } catch (Exception | AssertionError error) {
            browser.close();
            throw error;
        }
    }

    private static FixtureSocket connectChat(WebSocketStompClient client, FixtureBrowser browser) throws Exception {
        var handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("http://127.0.0.1:5173");
        handshake.set("Cookie", browser.cookies().getCookieStore().getCookies().stream()
                .map(cookie -> cookie.getName() + "=" + cookie.getValue()).collect(Collectors.joining("; ")));
        var connect = new StompHeaders();
        connect.set("X-CSRF-TOKEN", browser.csrf());
        var closed = new CompletableFuture<Void>();
        var stomp = client.connectAsync(browser.base().replace("http:", "ws:") + "/ws/chat", handshake, connect,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleTransportError(StompSession session, Throwable error) {
                        closed.complete(null);
                    }
                }).get(5, TimeUnit.SECONDS);
        return new FixtureSocket(stomp, closed);
    }

    private static BlockingQueue<String> subscribe(StompSession session, String destination) {
        var frames = new LinkedBlockingQueue<String>();
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) { return byte[].class; }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                frames.add(new String((byte[]) payload, StandardCharsets.UTF_8));
            }
        });
        return frames;
    }

    private static void sendChat(StompSession session, String payload) {
        sendJson(session, "/app/chat.send", payload);
    }

    private static void sendJson(StompSession session, String destination, String payload) {
        var headers = new StompHeaders();
        headers.setDestination(destination);
        headers.setContentType(MimeTypeUtils.APPLICATION_JSON);
        session.send(headers, payload.getBytes(StandardCharsets.UTF_8));
    }

    private static void awaitReady(StompSession session) throws Exception {
        assertThat(subscribe(session, "/app/chat.ready").poll(5, TimeUnit.SECONDS)).isEqualTo("ready");
    }

    /**
     * This browser fixture keeps the actual test user's HTTP session cookie.
     * <p>Responsibility — Use the saved login for API requests and sign-out during live updates.
     */
    private record FixtureBrowser(HttpClient client, CookieManager cookies, String base, String csrf)
            implements AutoCloseable {
        HttpResponse<String> get(String path) throws Exception {
            return client.send(HttpRequest.newBuilder(URI.create(base + path)).build(), HttpResponse.BodyHandlers.ofString());
        }

        int post(String path, String body) throws Exception {
            var request = HttpRequest.newBuilder(URI.create(base + path)).header("X-CSRF-TOKEN", csrf)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build();
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }

        HttpResponse<Void> logout() throws Exception {
            return client.send(HttpRequest.newBuilder(URI.create(base + "/api/logout")).header("X-CSRF-TOKEN", csrf)
                    .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
        }

        @Override
        public void close() { client.close(); }
    }

    /**
     * This fixture keeps one independent STOMP session.
     * <p>Responsibility — Let tests observe when a user's HTTP logout closes the socket.
     */
    private record FixtureSocket(StompSession session, CompletableFuture<Void> closed) {}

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
                String original = "[]";
                for (String ordered : new String[]{"[\"JavaScript\",\"Java\"]", skills}) {
                    var save = HttpRequest.newBuilder(URI.create(base + "/api/me/skills"))
                            .header("X-CSRF-TOKEN", body.get("csrfToken").asString())
                            .header("Content-Type", "application/json")
                            .PUT(HttpRequest.BodyPublishers.ofString("{\"skills\":" + ordered
                                    + ",\"originalSkills\":" + original + "}")).build();
                    original = ordered;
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
        respond(server, path, () -> json);
    }

    private static void respond(HttpServer server, String path, Supplier<String> json) {
        server.createContext(path, exchange -> {
            try (exchange) {
                exchange.getRequestBody().readAllBytes();
                byte[] bytes = json.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
    }
}
