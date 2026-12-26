package dev.devpartner.dto;

import dev.devpartner.model.Profile;

import java.util.List;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Carry the name, photo, account details and skills that the frontend needs to
 * display a profile.
 */
public record ProfileResponse(String name, String username, String avatar, String provider, List<String> skills) {
    public static ProfileResponse from(Profile profile) {
        return new ProfileResponse(profile.getDisplayName(), profile.getUsername(), profile.getAvatarUrl(),
                profile.getProvider(), profile.getSkills());
    }
}
