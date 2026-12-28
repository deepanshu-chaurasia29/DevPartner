package dev.devpartner.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * This response supplies the browser's ICE settings for an accepted voice call.
 * <p>Responsibility — Give each participant relay URLs and temporary credentials without exposing the shared secret.
 */
public record VoiceIceConfiguration(List<IceServer> iceServers, String iceTransportPolicy) {
    /**
     * This describes one STUN or TURN server in the WebRTC configuration.
     * <p>Responsibility — Include a temporary username and password when a relay requires authentication.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record IceServer(List<String> urls, String username, String credential) {}
}
