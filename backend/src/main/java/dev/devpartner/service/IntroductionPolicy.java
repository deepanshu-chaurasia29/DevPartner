package dev.devpartner.service;

import dev.devpartner.dto.Introduction;
import dev.devpartner.model.Profile;
import dev.devpartner.model.SkillIds;
import java.util.*;

/** A student can offer help with a skill even if the requester is learning it.
 * <p>Responsibility — Suggest a specific introduction and verify the offer again before sending.
 */
final class IntroductionPolicy {
    private static final List<String> GOALS = List.of("Project collaboration", "Hackathon teammates", "Offering mentorship");

    private IntroductionPolicy() {}

    static Introduction suggest(Profile viewer, Profile other, SearchPlan plan) {
        var terms = new LinkedHashSet<String>();
        if (plan != null) terms.addAll(plan.targets());
        terms.addAll(MatchingTerms.contributionMatches(MatchingTerms.words(viewer.discoveryField("needs")),
                new HashSet<>(other.matchingSkills())));
        terms.retainAll(other.matchingSkills());
        if (terms.isEmpty()) return null;
        String requested = plan == null ? null : plan.intent();
        for (String goal : GOALS) {
            if (!other.getOpenTo().contains(goal)) continue;
            if (requested != null ? !goal.equals(requested)
                    : !(viewer.getOpenTo().contains(goal) || (goal.equals("Offering mentorship")
                    && viewer.getOpenTo().contains("Seeking mentorship")))) continue;
            return new Introduction(goal, SkillIds.label(terms.getFirst()));
        }
        return null;
    }

    static String validate(Profile other, Introduction request) {
        String skill = request.skill();
        if (request.goal() == null || !GOALS.contains(request.goal()) || !other.getOpenTo().contains(request.goal())
                || skill == null || skill.length() > 80 || !SkillIds.valid(skill)
                || !other.matchingSkills().contains(SkillIds.id(skill))) return null;
        return request.goal() + " · " + SkillIds.label(SkillIds.id(skill));
    }
}
