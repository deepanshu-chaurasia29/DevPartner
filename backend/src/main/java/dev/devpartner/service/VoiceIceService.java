package dev.devpartner.service;

import dev.devpartner.dto.VoiceIceConfiguration;
import dev.devpartner.dto.VoiceIceConfiguration.IceServer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * coturn uses short-lived credentials issued by the backend.
 * <p>Responsibility — Sign credentials for authorized call participants and keep the relay secret server-side.
 */
@Service
public class VoiceIceService {
    private final List<String> stunUrls;
    private final List<String> turnUrls;
    private final String secret;
    private final long ttl;
    private final boolean relayOnly;
    private final boolean local;

    public VoiceIceService(@Value("${app.origin}") String origin,
                           @Value("${app.voice.stun-urls:}") String stunUrls,
                           @Value("${app.voice.turn-urls:}") String turnUrls,
                           @Value("${app.voice.turn-secret:}") String secret,
                           @Value("${app.voice.turn-ttl-seconds:7200}") long ttl,
                           @Value("${app.voice.relay-only:false}") boolean relayOnly) {
        this.stunUrls = urls(stunUrls);
        this.turnUrls = urls(turnUrls);
        this.secret = secret;
        this.ttl = ttl;
        this.relayOnly = relayOnly;
        this.local = List.of("localhost", "127.0.0.1", "[::1]").contains(URI.create(origin).getHost());
    }

    public boolean available() {
        return hasRelay() || local && !relayOnly && turnUrls.isEmpty() && secret.isBlank();
    }

    public VoiceIceConfiguration credentials(UUID participant, Instant acceptedAt) {
        var servers = new ArrayList<IceServer>();
        if (!stunUrls.isEmpty()) {
            servers.add(new IceServer(stunUrls, null, null));
        }
        if (hasRelay()) {
            // Cacheable for this call participant until the next credential window.
            long now = Instant.now().getEpochSecond();
            long elapsed = Math.max(0, now - acceptedAt.getEpochSecond());
            long expiry = acceptedAt.getEpochSecond() + (elapsed / ttl + 1) * ttl;
            String username = expiry + ":" + participant;
            servers.add(new IceServer(turnUrls, username, password(username)));
        }
        return new VoiceIceConfiguration(List.copyOf(servers), relayOnly ? "relay" : "all");
    }

    private boolean hasRelay() {
        return !turnUrls.isEmpty() && secret.length() >= 32 && ttl >= 60 && ttl <= 86_400
                && turnUrls.stream().allMatch(url -> url.startsWith("turn:") || url.startsWith("turns:"));
    }

    private String password(String username) {
        try {
            // coturn's shared-secret credential format specifies HMAC-SHA1.
            var mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA1"));
            return Base64.getEncoder().encodeToString(mac.doFinal(username.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException error) {
            throw new IllegalStateException("Could not issue a TURN credential.", error);
        }
    }

    private static List<String> urls(String value) {
        return Arrays.stream(value.split(",")).map(String::strip).filter(url -> !url.isEmpty()).toList();
    }
}
