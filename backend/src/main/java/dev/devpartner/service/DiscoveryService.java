package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.DiscoveryDao;
import dev.devpartner.dto.*;
import dev.devpartner.model.*;
import dev.devpartner.repo.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

import static dev.devpartner.model.ConnectionRequest.Status.*;
import static dev.devpartner.service.MatchingTerms.field;

/**
 * This service coordinates one Discover request.
 * <p>Responsibility — Retrieve eligible students, rank the shortlist, remove duplicates and page the result.
 */
@Service
@RequiredArgsConstructor
public class DiscoveryService {
    private static final int LIMIT = 600;
    static final int PAGE = 20;
    static final int MAX_PAGES = LIMIT / PAGE;
    private static final List<String> SECTIONS = List.of("FOR_YOU","SIMILAR","COMPLEMENTARY","PROJECT",
            "HACKATHON","LEARNING","WANTED");
    private final ProfileRepository profiles;
    private final DiscoveryDao dao;
    private final DiscoveryFeedbackRepository feedback;
    private final ConnectionRequestRepository connections;
    private final SearchPlanner planner;
    private final CompatibilityService ranking;
    private final SkillPolicy skills;

    /** A ranked candidate. Responsibility — Keep private scoring context inside the service until the page is selected. */
    private record Row(Profile person, String section, Compatibility fit, SkillPolicy.Match overlap) {
        UUID key() { return person.getPublicId(); }
        double score() { return fit.score()==null ? -1 : fit.score(); }
    }

    private static final Comparator<Row> ORDER = Comparator.comparingDouble(Row::score).reversed()
            .thenComparing(r -> r.key().toString());

    // Keep visibility checks and bulk profile loading on the same database snapshot.
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public DiscoveryPage search(String account, DiscoveryQuery query) {
        var owner = profiles.findById(account).filter(Profile::active).orElseThrow(ProfileAccess::hidden);
        return search(owner, planner.plan(query));
    }

    // The original matches endpoint uses the same ranked profiles and privacy checks as Discover.
    DiscoveryPage similar(Profile owner, int page) {
        return search(owner, planner.plan(new DiscoveryQuery("SIMILAR", null, null, null, null,
                null, null, null, null, null, null, null, page)));
    }

    private DiscoveryPage search(Profile owner, SearchPlan plan) {
        var base = ranking.prepare(owner,plan);
        // For exact Similar queries SQL already has the final ordering. Fetch profile data only for this page.
        if (plan.mode().equals("SIMILAR") && plan.minimum() == 0 && base.prefixes().isEmpty()
                && (plan.requiresSharedSkill() || !plan.required().isEmpty())) {
            var ids = dao.keys(owner, base, LIMIT + 1, 0);
            int size = Math.min(ids.size(), LIMIT);
            int from = Math.min(plan.page() * PAGE, size);
            int to = Math.min(from + PAGE, size);
            var page = dao.hydrate(ids.subList(from, to)).stream().map(person -> {
                var match = skills.compareSorted(owner.matchingSkills(), person.matchingSkills());
                return new Row(person, plan.mode(), ranking.evaluate(base, person, match), match);
            }).toList();
            return new DiscoveryPage(cards(owner,page,plan),plan.page(),to<size,ids.size()>LIMIT,plan.corrections());
        }
        var rows = new ArrayList<Row>();
        var viewerSkills = owner.matchingSkills();
        boolean complementary = plan.mode().equals("COMPLEMENTARY");
        // Count eligible rows, not discarded clones. Only one extra eligible row is needed.
        for (int offset = 0; rows.size() <= LIMIT; offset += LIMIT + 1) {
            var people = dao.hydrate(dao.keys(owner,base,LIMIT+1,offset));
            for (Profile person : people) {
                var overlap = skills.compareSorted(viewerSkills,person.matchingSkills());
                if (plan.requiresSharedSkill() && overlap.shared()==0) continue;
                var fit = ranking.evaluate(base,person,overlap);
                if (plan.minimum()>0 && (fit.score()==null || fit.score()<plan.minimum())) continue;
                if (complementary && fit.complementary().isEmpty() && !fit.wanted()
                        && (plan.usesProfileSkills() || fit.matching().isEmpty())) continue;
                rows.add(new Row(person,plan.mode(),fit,overlap));
                if (rows.size() > LIMIT) break;
            }
            if (people.size() <= LIMIT || !complementary) break;
        }
        boolean limited = rows.size() > LIMIT;
        var desired = base.desired();
        Comparator<Row> priority = Comparator.comparingInt(row -> {
            if (!row.person().getOpenTo().contains(plan.intent())) return 0;
            return Collections.disjoint(desired, row.person().matchingSkills()) ? 1 : 2;
        });
        rows.sort(base.roleSearch() ? priority.reversed().thenComparing(ORDER) : ORDER);
        if (limited) rows.removeLast();
        boolean feed = plan.mode().equals("FOR_YOU") && !plan.explicit() && plan.minimum()==0
                && plan.college().isEmpty() && plan.branch().isEmpty() && plan.year().isEmpty()
                && plan.availability().isEmpty() && plan.level()==0;
        if (feed) rows = diversify(rows);
        int from = Math.min(plan.page()*PAGE,rows.size());
        int to = Math.min(rows.size(),from+PAGE);
        var page = rows.subList(from,to);
        return new DiscoveryPage(cards(owner,page,plan),plan.page(),to<rows.size(),limited,plan.corrections());
    }

    // Reserve one card for each supported interest before filling the general recommendations.
    private ArrayList<Row> diversify(List<Row> sorted) {
        var result = new ArrayList<Row>();
        var chosen = new HashSet<UUID>();
        for (String section : SECTIONS) {
            var match = sorted.stream().filter(r -> !chosen.contains(r.key())).filter(r -> switch(section) {
                case "SIMILAR" -> r.overlap().shared()>0;
                case "COMPLEMENTARY" -> !r.fit().complementary().isEmpty();
                case "PROJECT" -> r.person().getOpenTo().contains("Project collaboration");
                case "HACKATHON" -> r.person().getOpenTo().contains("Hackathon teammates");
                case "LEARNING" -> r.fit().learning();
                case "WANTED" -> r.fit().wanted();
                default -> true;
            }).findFirst();
            match.ifPresent(r -> {
                chosen.add(r.key());
                result.add(new Row(r.person(),section,r.fit(),r.overlap()));
            });
        }
        for (var r : sorted) if (!chosen.contains(r.key())) {
            result.add(new Row(r.person(),"MORE",r.fit(),r.overlap()));
        }
        return result;
    }

    private List<DiscoveryPage.Result> cards(Profile viewer,List<Row> page,SearchPlan plan) {
        if (page.isEmpty()) return List.of();
        String owner = viewer.getAccountId();
        var keys = page.stream().map(Row::key).toList();
        // Feedback affects card actions only. Load it for this page, never the entire shortlist.
        var choices = feedback.findByViewerAndSubjectIn(viewer.getPublicId(),keys).stream()
                .collect(Collectors.toMap(DiscoveryFeedback::getSubject,f -> f));
        var incoming = connections.findIncomingKeys(owner,PENDING,keys);
        var outgoing = connections.findOutgoingStatuses(owner,keys).stream()
                .collect(Collectors.toMap(ConnectionRequestRepository.OutgoingStatus::getRecipientKey,
                        ConnectionRequestRepository.OutgoingStatus::getStatus));
        var accepted = connections.findIncomingKeys(owner,ACCEPTED,keys);
        return page.stream().map(r -> {
            var p = r.person();
            var choice = choices.get(r.key());
            var status = outgoing.get(r.key());
            String action = accepted.contains(r.key()) || status==ACCEPTED ? "CONNECTED" :
                    incoming.contains(r.key()) ? "INCOMING" : status==PENDING ? "REQUEST_SENT" :
                    status==REJECTED ? "CLOSED" : r.overlap().canInvite() ? "AVAILABLE" : "VIEW";
            return new DiscoveryPage.Result(r.key(),p.getDisplayName(),p.getUsername(),p.getHeadline(),p.getCustomAvatar(),
                    field(p,"college"),field(p,"branch"),field(p,"availability"),p.getOpenTo(),
                    r.fit(),r.section(),choice!=null && choice.isSaved(),choice!=null && choice.getPreference()>0,
                    r.overlap().shared(),r.overlap().searched(),r.overlap().percentage(),r.overlap().confidence(),action,
                    MatchingTerms.labels(r.overlap().ids()), action.equals("VIEW")
                            ? IntroductionPolicy.suggest(viewer, p, plan) : null);
        }).toList();
    }
}
