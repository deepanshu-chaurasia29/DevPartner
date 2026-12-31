package dev.devpartner.dto;

import java.util.*;

/**
 * A page is the result of one personalised search.
 * <p>Responsibility — Return public evidence, page information and any spelling corrections to Discover.
 */
public record DiscoveryPage(List<Result> results, int page, boolean hasNext, boolean limited,
                            List<String> corrections) {
    /**
     * This card describes one result.
     * <p>Responsibility — Separate compatibility evidence from shared skills and the viewer's actions.
     */
    public record Result(UUID developerKey, String name, String username, String headline, String avatar,
                         String college, String branch, String availability, List<String> openTo,
                         Compatibility compatibility, String section, boolean saved, boolean relevant,
                         int sharedSkillCount, int searchedSkillCount, Double matchPercentage, String confidence,
                         String connectionState, List<String> sharedSkills, Introduction introduction) {}
}
