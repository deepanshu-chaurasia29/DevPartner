package dev.devpartner.controller;

import dev.devpartner.dto.VoiceIceConfiguration;
import dev.devpartner.dto.VoiceSignal;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.VoiceCallService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.util.UUID;

/**
 * This controller receives private voice signaling and ICE configuration requests.
 * <p>Responsibility — Pass actions to the call service with the verified user and socket identity.
 */
@RestController
public class VoiceCallController {
    private final VoiceCallService calls;
    private final OAuthIdentityMapper identities;

    public VoiceCallController(VoiceCallService calls, OAuthIdentityMapper identities) {
        this.calls = calls;
        this.identities = identities;
    }

    @SubscribeMapping("/voice.ready")
    public String ready() {
        return "ready";
    }

    @MessageMapping("/voice.signal")
    public void signal(Principal user, @Header("simpSessionId") String socket, VoiceSignal signal) {
        calls.signal(user.getName(), socket, signal);
    }

    @MessageExceptionHandler(MessageConversionException.class)
    public void ignoreMalformedSignal() {
        // SDP and ICE payloads can include network information. Keep malformed payloads out of application logs.
    }

    @GetMapping("/api/me/voice/{callId}/ice")
    public ResponseEntity<VoiceIceConfiguration> ice(OAuth2AuthenticationToken auth, @PathVariable UUID callId) {
        var config = calls.configuration(identities.from(auth).accountId(), callId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(config);
    }
}
