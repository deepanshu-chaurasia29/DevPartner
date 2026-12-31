package dev.devpartner.service;

import java.util.*;

/**
 * This plan holds a validated search.
 * <p>Responsibility — Give the database and ranking service identical skill IDs and hard requirements.
 */
public record SearchPlan(String mode, Set<String> required, Set<String> optional, String text, String project,
                         String college, String branch, String year, String collaboration, String availability,
                         int level, int minimum, int page, List<String> corrections) {
    public String intent() {
        if (!collaboration.isEmpty()) return collaboration;
        return switch (mode) {
            case "PROJECT" -> "Project collaboration";
            case "HACKATHON" -> "Hackathon teammates";
            case "MENTORSHIP" -> "Offering mentorship";
            default -> null;
        };
    }

    public Set<String> targets() {
        var result = new LinkedHashSet<>(required);
        result.addAll(optional);
        return result;
    }
    public boolean usesProfileSkills() {
        return required.isEmpty() && optional.isEmpty();
    }
    public boolean requiresSharedSkill() {
        return mode.equals("SIMILAR") && usesProfileSkills() && text.isEmpty() && project.isEmpty();
    }
    public boolean explicit() {
        return !targets().isEmpty() || !text.isEmpty() || !project.isEmpty() || !collaboration.isEmpty();
    }
}
