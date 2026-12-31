package dev.devpartner.service;

import dev.devpartner.dto.DiscoveryQuery;
import dev.devpartner.model.SkillIds;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

/**
 * This service interprets the user's search terms.
 * <p>Responsibility — Validate filters and resolve aliases and clear spelling mistakes before looking up candidates.
 */
@Service
public class SearchPlanner {
    private static final Set<String> MODES = Set.of("FOR_YOU","SIMILAR","COMPLEMENTARY","PROJECT","HACKATHON",
            "CODING","STUDY","MENTORSHIP","OPEN","SAVED","HIDDEN");

    public SearchPlan plan(DiscoveryQuery q) {
        String mode = clean(q.mode(),24);
        if (mode.isEmpty()) mode = "FOR_YOU";
        var corrections = new ArrayList<String>();
        var required = tags(q.required(),corrections);
        var optional = tags(q.optional(),corrections);
        var keyword = clean(q.keywords(),100);
        if (!keyword.isEmpty()) {
            String exact = resolve(keyword, corrections);
            if (SkillIds.terms().contains(exact) || SkillIds.terms().contains(SkillIds.compact(keyword))) {
                // A recognised keyword is an explicit skill search. Preferred tags remain optional.
                required.add(exact);
                keyword = "";
            }
        }
        optional.removeAll(required);
        int page = q.page() == null ? 0 : q.page();
        int minimum = q.minimum() == null ? 0 : q.minimum();
        String availability = clean(q.availability(),20);
        String goal = clean(q.collaboration(),60);
        String year = clean(q.year(),2);
        String proficiency = clean(q.level(),18);
        int level = StudentPolicy.PROFICIENCY.indexOf(proficiency) + 1;
        if (page < 0 || page > 10000 || minimum < 0 || minimum > 100 || (!proficiency.isEmpty() && level == 0) || !MODES.contains(mode)
                || (!goal.isEmpty() && !StudentPolicy.COLLABORATION_GOALS.contains(goal)) || (!year.isEmpty() && !year.matches("([1-9]|10)"))
                || (!availability.isEmpty() && !StudentPolicy.AVAILABILITY.contains(availability))
                || required.size() + optional.size() > 30) throw invalid();
        return new SearchPlan(mode,required,optional,keyword,clean(q.project(),300),clean(q.college(),120),
                clean(q.branch(),120),year,goal,availability,level,minimum,page,corrections);
    }

    private Set<String> tags(String raw, List<String> corrections) {
        var result = new LinkedHashSet<String>();
        for (String tag : clean(raw,1200).split(",")) {
            if (tag.isBlank()) continue;
            String name = clean(tag,40);
            if (!SkillIds.valid(SkillIds.compact(name))) throw invalid();
            result.add(resolve(name,corrections));
        }
        return result;
    }

    private String resolve(String name,List<String> corrections) {
        String key = SkillIds.compact(name);
        if (SkillIds.terms().contains(key) || key.length()<5 || !key.matches("[a-z0-9]+")) return SkillIds.id(name);
        var candidates = new HashSet<String>();
        for (String term : SkillIds.terms()) {
            if (Math.abs(term.length()-key.length())<=1 && oneEdit(key,term)) candidates.add(SkillIds.id(term));
        }
        if (candidates.size()!=1) return key;
        var corrected = candidates.iterator().next();
        corrections.add(name + " → " + SkillIds.label(corrected));
        return corrected;
    }

    // Accept a single insertion, deletion, substitution or adjacent swap, never a fuzzy profile assertion.
    private boolean oneEdit(String a,String b) {
        if (a.length()<b.length()) return oneEdit(b,a);
        int i=0;
        while (i<b.length() && a.charAt(i)==b.charAt(i)) i++;
        if (i==b.length()) return true;
        if (a.length()>b.length()) return a.substring(i+1).equals(b.substring(i));
        return a.substring(i+1).equals(b.substring(i+1)) ||
                i+1<a.length() && a.charAt(i)==b.charAt(i+1) && b.charAt(i)==a.charAt(i+1)
                        && a.substring(i+2).equals(b.substring(i+2));
    }

    private String clean(String s,int max) {
        if (s==null) return "";
        if (s.length()>max || s.codePoints().anyMatch(Character::isISOControl)) throw invalid();
        return s.strip();
    }
    private ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Check your search filters and skill names.");
    }
}
