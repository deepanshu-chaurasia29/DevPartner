package dev.devpartner.service;

import dev.devpartner.exception.InvalidSkillsException;
import dev.devpartner.model.SkillIds;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.ArrayList;

/**
 * SkillPolicy defines which skill names a user can save, including names like C++ and Node.js.
 * <p>Responsibility — Reject invalid tags and remove duplicates before ProfileService asks
 * ProfileDao to save the list. Compare saved skills consistently for search and connection requests.
 */
@Component
public class SkillPolicy {
    private static final int INVITATION_THRESHOLD_PERCENT = 60;

    // Allow .NET, joined names like Node.js or CI/CD, and endings like C++, C# or C++17.
    private static final int MAX_COUNT = 30;
    private static final int MAX_LENGTH = 40;

    public List<String> normalize(List<String> input) {
        if (input == null || input.isEmpty() || input.size() > MAX_COUNT) {
            throw new InvalidSkillsException("Choose 1 to 30 skills.");
        }
        var distinct = new LinkedHashMap<String, String>();
        for (String raw : input) {
            String skill = raw == null ? "" : raw.strip();
            if (skill.length() > MAX_LENGTH) {
                throw new InvalidSkillsException("Use up to 40 characters per skill.");
            }
            if (!SkillIds.valid(skill)) {
                throw new InvalidSkillsException(
                        "Use a skill name like Java, C++ or Node.js. Leave out spaces, brackets and braces.");
            }
            distinct.putIfAbsent(SkillIds.id(skill), skill);
        }
        return List.copyOf(distinct.values());
    }

    // Both inputs are sorted, distinct canonical IDs. Each pointer advances at most once per ID.
    public Match compareSorted(List<String> viewer, List<String> other) {
        var common = new ArrayList<String>();
        int i = 0, j = 0;
        while (i < viewer.size() && j < other.size()) {
            int order = viewer.get(i).compareTo(other.get(j));
            if (order == 0) common.add(viewer.get(i));
            if (order <= 0) i++;
            if (order >= 0) j++;
        }
        return new Match(List.copyOf(common), viewer.size(), other.size());
    }

    /**
     * This comparison measures the skills two profiles have in common.
     * <p>Responsibility — Report symmetric similarity and evidence separately from invitation eligibility.
     */
    public record Match(List<String> ids, int searched, int candidate) {
        public int shared() { return ids.size(); }
        public double similarity() {
            int total = searched + candidate;
            return total == 0 ? 0 : 2d * shared() / total;
        }
        public Double percentage() { return searched == 0 ? null : 200d * shared() / (searched + candidate); }
        public String confidence() {
            if (shared() <= 2) return "LOW";
            if (shared() <= 5) return "MODERATE";
            if (shared() <= 10) return "HIGH";
            return "VERY_HIGH";
        }
        public boolean canInvite() {
            return searched > 0 && shared() * 100 >= searched * INVITATION_THRESHOLD_PERCENT;
        }
    }

}
