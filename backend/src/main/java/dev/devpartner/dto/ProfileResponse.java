package dev.devpartner.dto;

import dev.devpartner.model.Profile;
import dev.devpartner.model.StudentDetails;
import dev.devpartner.model.Privacy;
import java.util.UUID;

import java.util.List;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Carry the name, photo, account details and skills that the frontend needs to
 * display a profile.
 */
public record ProfileResponse(String name, String username, String avatar, String provider, List<String> skills,
                              String headline, String location, String bio, String learningGoal, long revision,
                              String email, String onboarding, StudentDetails student, Privacy privacy,
                              String cover, boolean resume, UUID developerKey) {
    public static ProfileResponse from(Profile profile) {
        return new ProfileResponse(profile.getDisplayName(), profile.getUsername(), profile.getAvatarUrl(),
                profile.getProvider(), profile.getSkills(), profile.getHeadline(), profile.getLocation(),
                profile.getBio(), profile.getLearningGoal(), profile.getRevision(), profile.getEmail(),
                profile.getOnboarding(), profile.getStudent(), profile.getPrivacy(), profile.getCover(),
                profile.hasResume(), profile.getPublicId());
    }
}
