package dev.devpartner.dto;

import dev.devpartner.dto.VoiceSignal.IceCandidate;

import java.util.UUID;

/**
 * This is a call update delivered on a private STOMP queue.
 * <p>Responsibility — Tell the receiving tab what changed or pass along its peer's WebRTC details.
 */
public record VoiceEvent(UUID callId, String type, String peerName, String reason, String sdp, IceCandidate candidate) {
    public static VoiceEvent state(UUID callId, String type, String reason) {
        return new VoiceEvent(callId, type, null, reason, null, null);
    }
}
