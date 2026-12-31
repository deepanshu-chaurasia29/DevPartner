package dev.devpartner.service;

import dev.devpartner.model.Profile;
import dev.devpartner.model.SkillIds;

import java.util.*;

/**
 * These helpers separate skills someone has from topics and skills they want.
 * <p>Responsibility — Compare free text and technical categories without treating related tools as exact skills.
 */
final class MatchingTerms {
    private static final Set<String> STOP = Set.of("and","for","the","with","want","to","a","in","on","my",
            "build","looking","learn","project","projects","using","developer","development","team","need");
    private static final Map<String,Set<String>> ROLES = Map.of(
            "backend",Set.of("springboot","spring","django","node.js","express","fastapi","laravel","flask"),
            "frontend",Set.of("react","angular","vue.js","next.js","svelte","html","css"),
            "devops",Set.of("docker","kubernetes","terraform","jenkins"),
            "machinelearning",Set.of("pytorch","tensorflow","scikit-learn"));

    private MatchingTerms() {}

    static Set<String> words(String text) {
        var result = new LinkedHashSet<String>();
        if (text == null || text.isBlank()) return result;
        String value = text.toLowerCase(Locale.ROOT).replaceAll("machine\\s+learning","machinelearning")
                .replaceAll("spring\\s+boot","springboot").replaceAll("react\\s+js","reactjs");
        for (String token : value.split("[^\\p{L}\\p{Nd}.#+_/-]+")) {
            token = token.replaceAll("[.]+$","");
            if (!token.isBlank() && !STOP.contains(token) && SkillIds.valid(token)) result.add(SkillIds.id(token));
        }
        return result;
    }

    static String field(Profile profile,String key) {
        return profile.discoveryField(key);
    }

    static Set<String> overlap(Collection<String> a,Collection<String> b) {
        var result = new LinkedHashSet<>(a);
        result.retainAll(b);
        return result;
    }

    static Set<String> contribution(Set<String> needs,Set<String> known) {
        var matches = new LinkedHashSet<String>();
        for (String skill : needs) {
            if (known.contains(skill) || !Collections.disjoint(known,ROLES.getOrDefault(skill,Set.of()))) matches.add(skill);
        }
        return matches;
    }

    // Expand a requested role once, instead of scanning every need again for each known skill.
    static Set<String> expand(Set<String> needs) {
        var matches = new HashSet<>(needs);
        for (String need : needs) matches.addAll(ROLES.getOrDefault(need,Set.of()));
        return matches;
    }

    static Set<String> contributionMatches(Set<String> needs, Set<String> known) {
        var matches = expand(needs);
        matches.retainAll(known);
        return matches;
    }

    static List<String> labels(Collection<String> terms) { return terms.stream().map(SkillIds::label).toList(); }

    static double coverage(Collection<String> evidence, Collection<String> target) {
        return target.isEmpty() ? 0 : (double) overlap(target,evidence).size()/target.size();
    }
}
