package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.Compatibility;
import dev.devpartner.model.Profile;
import dev.devpartner.model.SkillIds;
import org.springframework.stereotype.Service;
import java.util.*;

import static dev.devpartner.service.MatchingTerms.*;

/**
 * The ranking service evaluates independent evidence on a scale from zero to one.
 * <p>Responsibility — Score candidates consistently and explain the evidence without revealing private fields.
 */
@Service
@RequiredArgsConstructor
public class CompatibilityService {
    private final RankingWeights settings;

    private static final Map<String,String> GOALS = Map.of("STUDY","Study partners","CODING","Coding partners");

    /** A prepared comparison. Responsibility — Reuse the viewer's targets across the candidate page. */
    public record Context(SearchPlan plan, Set<String> own, Set<String> targets, Set<String> needs,
                          Set<String> preferences, Set<String> prefixes, Set<String> learning,
                          Map<String,Double> points) {
        // Explicit filters stay hard. Role modes group willing students first without changing the score.
        public boolean roleSearch() {
            return Set.of("PROJECT","HACKATHON","MENTORSHIP").contains(plan.mode());
        }
        public Set<String> desired() {
            return plan.usesProfileSkills() ? expand(needs) : targets;
        }
    }

    public Context prepare(Profile me, SearchPlan plan) {
        var own = new LinkedHashSet<>(me.matchingSkills());
        var targets = plan.targets();
        var needs = words(field(me,"needs"));
        if (plan.usesProfileSkills()) targets.addAll(own);
        needs.removeAll(own);
        needs.removeAll(targets);
        String preference = plan.intent() != null ? plan.intent() : GOALS.get(plan.mode());
        var preferences = new LinkedHashSet<>(preference==null ? me.getOpenTo() : List.of(preference));
        var partial = new LinkedHashSet<String>();
        for (String tag : plan.optional()) {
            if (tag.length()<3 || SkillIds.terms().contains(tag)) continue;
            SkillIds.terms().stream().filter(term -> term.startsWith(tag)).map(SkillIds::id).limit(20).forEach(partial::add);
        }
        return new Context(plan,own,targets,needs,preferences,partial,words(field(me,"learning")),settings.points());
    }

    public Compatibility evaluate(Context c,Profile other, SkillPolicy.Match match) {
        var plan = c.plan();
        var known = new LinkedHashSet<>(other.matchingSkills());
        var shared = plan.usesProfileSkills() ? new LinkedHashSet<>(match.ids()) : overlap(c.targets(),known);
        var partial = overlap(c.prefixes(),known);
        partial.removeAll(shared);
        var values = new LinkedHashMap<String,Double>();
        var reasons = new ArrayList<String>();
        if (plan.usesProfileSkills() && !c.own().isEmpty()) {
            values.put("skills",match.similarity());
            if (match.shared()>0) reasons.add("You share " + match.shared() + (match.shared()==1?" skill":" skills")
                    + " across lists of " + match.searched() + " and " + match.candidate());
        } else if (!c.targets().isEmpty()) {
            long prefixes = plan.optional().stream().filter(t -> !shared.contains(t) && !SkillIds.terms().contains(t)
                    && partial.stream().anyMatch(s -> s.startsWith(t))).count();
            values.put("skills",(shared.size()+0.5*prefixes)/c.targets().size());
            if (!shared.isEmpty()) reasons.add(shared.size()+" of "+c.targets().size()+" selected skills");
            if (prefixes>0) reasons.add("Partial match for " + String.join(", ",labels(partial)));
        }
        if (!plan.text().isEmpty()) {
            reasons.add("Profile matches “" + plan.text() + "”");
        }
        var openTo = other.getOpenTo();
        if (!c.preferences().isEmpty()) {
            var sharedGoals = overlap(c.preferences(),openTo);
            values.put("collaboration",coverage(openTo,c.preferences()));
            if (!sharedGoals.isEmpty()) reasons.add("Open to " + String.join(", ",sharedGoals));
        }

        // Missing goals never turn an 80-point skill match into a perfect score.
        var weights = values.isEmpty() ? Map.<String,Double>of() : c.points();
        Double score = null;
        if (!values.isEmpty()) {
            values.putIfAbsent("skills",0d);
            values.putIfAbsent("collaboration",0d);
            score = values.get("skills") * weights.get("skills")
                    + values.get("collaboration") * weights.get("collaboration");
        }

        // These details describe the profile and choose feed sections. They do not earn points.
        var otherNeeds = words(field(other,"needs"));
        otherNeeds.removeAll(known);
        var reverse = contribution(otherNeeds,c.own());
        var complementary = new LinkedHashSet<String>();
        boolean showExtras = c.needs().isEmpty() &&
                Set.of("COMPLEMENTARY","PROJECT","HACKATHON","MENTORSHIP","FOR_YOU").contains(plan.mode());
        var neededSkills = showExtras ? Set.<String>of() : contributionMatches(c.needs(),known);
        for (String skill : known) {
            if (c.own().contains(skill) || c.targets().contains(skill)) continue;
            if (showExtras || neededSkills.contains(skill)) complementary.add(skill);
        }
        if (c.roleSearch() && !complementary.isEmpty() && !c.needs().isEmpty()) {
            reasons.add("Offers a skill you need · " + String.join(", ",labels(complementary)));
        }
        if (reasons.isEmpty()) reasons.add(score==null ? "Explore this public profile" : "No shared evidence on the selected criteria");
        boolean learning = !Collections.disjoint(c.learning(),words(field(other,"learning")));
        return new Compatibility(score,labels(shared),labels(complementary),
                reasons,values,weights,!reverse.isEmpty(),learning);
    }
}
