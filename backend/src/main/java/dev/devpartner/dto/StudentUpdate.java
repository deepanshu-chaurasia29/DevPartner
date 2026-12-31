package dev.devpartner.dto;

import dev.devpartner.model.Privacy;
import dev.devpartner.model.StudentDetails;
import java.util.List;

/**
 * This DTO carries a single saved section from the editor.
 * <p>Responsibility — Identify the edit and its original revision without accepting an account identifier.
 */
public record StudentUpdate(String section, Long revision, String username, StudentDetails student,
                            List<String> skills, Privacy privacy, UpdateProfileRequest personal) {}
