package dev.devpartner.dto;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Bring the editable fields and the version the user saw to the service.
 * A missing photo keeps the old one. An empty string removes it.
 */
public record UpdateProfileRequest(String name, String headline, String location, String bio,
                                   String learningGoal, Long revision, String photo) {}
