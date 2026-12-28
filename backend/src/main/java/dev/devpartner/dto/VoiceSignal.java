package dev.devpartner.dto;

import java.util.UUID;

/**
 * This is a call action or WebRTC signaling message sent by a browser.
 * <p>Responsibility — Carry the call identifier and the data needed for the selected action.
 */
public record VoiceSignal(UUID callId, Action action, UUID recipientKey, String sdp, IceCandidate candidate) {
    /**
     * These actions move a call forward or supply WebRTC connection details.
     * <p>Responsibility — Limit the WebSocket API to actions the server can authorize.
     */
    public enum Action {
        INVITE, ACCEPT, DECLINE, OFFER, ANSWER, ICE, HANG_UP
    }

    /**
     * An ICE candidate describes a network route a browser can try.
     * <p>Responsibility — Carry the route and media-line identifiers to the other browser.
     */
    public record IceCandidate(String candidate, String sdpMid, Integer sdpMLineIndex, String usernameFragment) {}
}
