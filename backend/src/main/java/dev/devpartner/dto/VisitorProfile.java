package dev.devpartner.dto;

import dev.devpartner.model.StudentDetails;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * This DTO is the visitor's view of a profile.
 * <p>Responsibility — Show permitted details and actions alongside skill similarity and confidence.
 */
public record VisitorProfile(UUID developerKey, String name, String username, String avatar, String cover, String headline,
                             String location, String bio, String learningGoal, List<String> skills, StudentDetails student,
                             String email, boolean resume, Boolean online, Instant lastSeen, String relationship,
                             boolean canMessage, boolean canCall, int sharedSkillCount, int searchedSkillCount,
                             Double matchPercentage, String confidence, Introduction introduction) {}
