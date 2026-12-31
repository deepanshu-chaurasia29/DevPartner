package dev.devpartner.service;

import dev.devpartner.dao.DiscoveryDao;
import dev.devpartner.dto.*;
import dev.devpartner.model.*;
import dev.devpartner.repo.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.*;

import static org.assertj.core.api.Assertions.*;

/**
 * These integration tests compare labelled student profiles in PostgreSQL.
 * <p>Responsibility — Exercise discovery eligibility, scores, private choices and ranking quality.
 */
@SpringBootTest
@Transactional
class DiscoveryTest {
    @Autowired DiscoveryService search;
    @Autowired DiscoveryDao candidates;
    @Autowired CompatibilityService scoring;
    @Autowired ProfileRepository profiles;
    @Autowired FeedbackService feedback;
    @Autowired DiscoveryFeedbackRepository choices;
    @Autowired ProfileAccess access;
    @Autowired SearchPlanner planner;
    private final String college = "Campus " + UUID.randomUUID();

    private Profile person(String name,String skills,Map<String,String> data,String... goals) {
        var p = new Profile(new AccountIdentity("github","test-"+UUID.randomUUID(),name,name,null));
        var fields = new HashMap<>(data);
        fields.put("college",college);
        p.replaceSkills(skills.isEmpty() ? List.of() : Arrays.asList(skills.split(",")));
        p.setStudent(new StudentDetails(fields,List.of(goals),List.of(),List.of(),List.of()));
        return profiles.saveAndFlush(p);
    }

    private DiscoveryQuery query(String mode,String required,String optional) {
        return new DiscoveryQuery(mode,null,required,optional,null,college,null,null,null,null,null,null,null);
    }

    private List<DiscoveryPage.Result> find(Profile p,DiscoveryQuery q) {
        return search.search(p.getAccountId(),q).results();
    }

    @Test
    void cardsShowSkillsBothProfilesSavedEvenWhenSearchingForSomethingElse() {
        var viewer = person("Owner","JS,Git,JavaScript",Map.of());
        person("Other","JavaScript,React,git,Docker",Map.of());
        person("NoOverlap","React",Map.of());
        var cards = find(viewer,query("SIMILAR","React",""));
        assertThat(cards).hasSize(2);
        assertThat(cards).allSatisfy(card -> {
            assertThat(card.sharedSkills()).hasSize(card.sharedSkillCount());
            assertThat(card.compatibility().matching()).containsExactly("React");
            if (card.name().equals("Other")) assertThat(card.sharedSkills()).containsExactlyInAnyOrder("JavaScript","Git");
            else assertThat(card.sharedSkills()).isEmpty();
        });
    }

    @Test
    void requirementsAreHardAndLearningIsNotExperience() {
        var viewer = person("Owner","Java",Map.of());
        person("Hit","JavaScript,React,MachineLearning,JS",Map.of("level.react","Advanced","branch","CSE",
                "year","2","availability","Weekends","level.javascript","Expert","level.machinelearning","Intermediate"),
                "Hackathon teammates");
        person("Near","Java,React",Map.of("learning","JavaScript, ML"));
        var q = new DiscoveryQuery("HACKATHON",null,"JS,ReactJS,ML",null,null,college,"CSE","2",
                "Hackathon teammates","Weekends","Intermediate",0,0);
        var hit = find(viewer,q);
        assertThat(hit).extracting(DiscoveryPage.Result::name).containsExactly("Hit");
        assertThat(hit.getFirst().compatibility().matching()).containsExactly("JavaScript","React","MachineLearning");
        assertThat(find(viewer,query("OPEN","Java",""))).extracting(DiscoveryPage.Result::name).containsExactly("Near");
        var corrected = search.search(viewer.getAccountId(),query("OPEN","Javscript",""));
        assertThat(corrected.corrections()).hasSize(1);
        assertThat(corrected.results()).extracting(DiscoveryPage.Result::name).containsExactly("Hit");
        assertThat(find(viewer,query("OPEN","Rea",""))).isEmpty();
        assertThat(find(viewer,query("OPEN","","Reac"))).hasSize(2);
        assertThatThrownBy(() -> planner.plan(query("UNKNOWN","",""))).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void projectsCanBeFilteredButOnlySkillsAndGoalsEarnPoints() {
        var me = person("Owner","Java,SpringBoot",Map.of("needs","React"),"Project collaboration");
        var good = person("Partner","React",Map.of("needs","Backend development"),"Project collaboration");
        good.setStudent(new StudentDetails(good.getStudent().fields(),good.getStudent().openTo(),List.of(),
                List.of(new StudentDetails.Project("Campus shop","Web interface","React","","","Completed","Frontend")),List.of()));
        profiles.flush();
        person("One way","React",Map.of(),"Project collaboration");
        person("Same","SpringBoot,Java",Map.of());
        var results = find(me,query("PROJECT","",""));
        assertThat(results.getLast().name()).isEqualTo("Same");
        assertThat(results.getLast().compatibility().score()).isEqualTo(80d);
        assertThat(results.subList(0,2)).allMatch(row -> row.compatibility().score()==20d);
        assertThat(results.getFirst().introduction().skill()).isEqualTo("React");
        var project = new DiscoveryQuery("PROJECT",null,null,null,"Campus shop",college,null,null,null,null,null,null,0);
        var filtered = find(me,project);
        assertThat(filtered).extracting(DiscoveryPage.Result::name).containsExactly("Partner");
        var fit = filtered.getFirst().compatibility();
        assertThat(fit.score()).isEqualTo(20d);
        assertThat(fit.wanted()).isTrue();
        assertThat(fit.complementary()).contains("React");
        assertThat(fit.reasons()).noneMatch(reason -> reason.contains("Campus shop"));
        assertThat(find(me,query("PROJECT","Java",""))).extracting(DiscoveryPage.Result::name).containsExactly("Same");
    }

    @Test
    void privacyStatusBlocksAndFeedbackAreEnforcedBeforeRanking() {
        var a = person("A","Java",Map.of());
        var b = person("B","Java",Map.of());
        var hidden = person("Private","Java",Map.of());
        hidden.setPrivacy(new Privacy("connections","private","private","private","connections","connections","private","private"));
        for (String status : List.of("DELETED","SUSPENDED")) {
            var excluded = person(status,"Java",Map.of());
            org.springframework.test.util.ReflectionTestUtils.setField(excluded,"accountStatus",status);
        }
        profiles.flush();
        var q = query("SIMILAR","","");
        assertThat(find(a,q)).extracting(DiscoveryPage.Result::name).containsExactly("B");
        feedback.apply(a.getAccountId(),b.getPublicId(),"IMPRESSION");
        assertThat(choices.findByViewerAndSubject(a.getPublicId(),b.getPublicId())).isEmpty();
        feedback.apply(a.getAccountId(),b.getPublicId(),"SAVE");
        assertThat(find(a,query("SAVED","",""))).hasSize(1);
        feedback.apply(a.getAccountId(),b.getPublicId(),"HIDE");
        assertThat(find(a,q)).isEmpty();
        assertThat(find(b,q)).hasSize(1);
        feedback.apply(a.getAccountId(),b.getPublicId(),"BLOCK");
        assertThat(find(b,q)).isEmpty();
        assertThatThrownBy(()->access.check(b.getAccountId(),a.getPublicId())).isInstanceOf(ResponseStatusException.class);
        feedback.apply(a.getAccountId(),b.getPublicId(),"RESTORE");
        assertThat(find(b,q)).hasSize(1);
    }

    @Test
    void sameSearchAdaptsToTheViewerAndHandlesEmptyProfiles() {
        var a = person("A","Java",Map.of("interests","Robotics"),"Coding partners");
        var b = person("B","Python",Map.of("interests","Finance"),"Study partners");
        person("Code","Java,Git",Map.of("interests","Robotics"),"Coding partners");
        person("Study","Python,Git",Map.of("interests","Finance"),"Study partners");
        var newcomer = person("New","",Map.of());
        var q = query("FOR_YOU","Git","");
        assertThat(find(a,q).getFirst().name()).isEqualTo("Code");
        assertThat(find(b,q).getFirst().name()).isEqualTo("Study");
        assertThat(find(newcomer,q)).hasSize(2);
        assertThat(find(newcomer,query("FOR_YOU","",""))).allMatch(row -> row.compatibility().score()==null);
        assertThat(find(newcomer,query("SIMILAR","",""))).isEmpty();
    }

    @Test
    void optionalSkillsAreSoftAndVisitsNeverSubstituteForDeclaredInterests() {
        var owner = person("Owner","Java",Map.of("measureDiscovery","yes"));
        var first = person("First","Git",Map.of("interests","Robotics"));
        var second = person("Second","Git",Map.of("interests","Robotics"));
        var next = person("Next","Git",Map.of("interests","Robotics"));
        var peer = person("Peer","Git",Map.of());
        assertThat(find(owner,query("OPEN","","Python"))).hasSize(4);
        for (var p : List.of(first, second)) {
            feedback.apply(owner.getAccountId(),p.getPublicId(),"IMPRESSION");
            feedback.apply(owner.getAccountId(),p.getPublicId(),"VISIT");
            feedback.apply(owner.getAccountId(),p.getPublicId(),"VISIT");
        }
        var interest=find(owner,query("OPEN","","")).stream().filter(x->x.developerKey().equals(next.getPublicId()))
                .findFirst().orElseThrow().compatibility();
        assertThat(interest.criteria()).containsOnlyKeys("skills","collaboration");
        assertThat(find(peer,query("OPEN","",""))).extracting(x->x.compatibility().score()).containsExactly(80d,80d,80d,0d);
        assertThat(find(owner,query("OPEN","Git",""))).allMatch(x->x.compatibility().score()==80d);
    }

    @Test
    void theFeedReservesDistinctProfilesForAllSevenSections() {
        var me = person("Owner","Java,SpringBoot", Map.of("needs","React","learning","GraphQL"),
                "Project collaboration","Hackathon teammates");
        for (int i=0;i<12;i++) {
            person("Partner "+i,"Java,SpringBoot,React",Map.of("needs","Backend","learning","GraphQL"),
                    "Project collaboration","Hackathon teammates");
        }
        // Offer backend experience to people who have React and need it.
        for (int i=0;i<8;i++) {
            person("Frontend "+i,"React",Map.of("needs","Backend","learning","GraphQL"),
                    "Project collaboration","Hackathon teammates");
        }
        var feed = find(me,new DiscoveryQuery("FOR_YOU",null,null,null,null,null,null,null,null,null,null,null,0));
        assertThat(feed).extracting(DiscoveryPage.Result::developerKey).doesNotHaveDuplicates();
        assertThat(feed).extracting(DiscoveryPage.Result::section).startsWith("FOR_YOU","SIMILAR","COMPLEMENTARY",
                "PROJECT","HACKATHON","LEARNING","WANTED");
    }

    @Test
    void keywordsPartialPreferencesAndExplicitComplementarySearchUseActualEvidence() {
        var viewer = person("Owner","Java",Map.of("needs","React"));
        person("Campus Builder","React",Map.of());
        person("Other","Java",Map.of());
        var keyword = new DiscoveryQuery("OPEN","Campus Builder",null,null,null,college,null,null,null,null,null,null,0);
        assertThat(find(viewer,keyword)).extracting(DiscoveryPage.Result::name).containsExactly("Campus Builder");
        var partial = find(viewer,query("OPEN","","Reac"));
        assertThat(partial.getFirst().compatibility().criteria()).containsEntry("skills",0.5);
        assertThat(partial.getFirst().compatibility().reasons()).contains("Partial match for React");
        assertThat(partial.getLast().compatibility().score()).isLessThan(partial.getFirst().compatibility().score());
        assertThat(find(viewer,query("COMPLEMENTARY","React",""))).extracting(DiscoveryPage.Result::name)
                .containsExactly("Campus Builder");
    }

    @Test
    void thirtyVersusOneAndAnExplicitSearchHaveDifferentScoringRules() {
        var names = new ArrayList<String>();
        names.add("Java");
        for (int i=1; i<30; i++) names.add("Tool"+i);
        var many = person("Thirty",String.join(",",names),Map.of());
        var one = person("One","Java,java",Map.of());
        var unrelated = person("Script","JavaScript",Map.of());
        var similar = query("SIMILAR","","");
        var match = find(many,similar).getFirst();
        assertThat(match.sharedSkillCount()).isEqualTo(1);
        assertThat(match.confidence()).isEqualTo("LOW");
        assertThat(match.matchPercentage()).isCloseTo(200d/31,within(1e-9));
        assertThat(match.compatibility().criteria()).doesNotContainKey("commonCount").containsEntry("skills",2d/31);
        assertThat(match.compatibility().score()).isCloseTo(80*2d/31,within(1e-9));
        assertThat(find(one,similar).getFirst().matchPercentage()).isEqualTo(match.matchPercentage());
        assertThat(find(unrelated,similar)).isEmpty();
        var java = new DiscoveryQuery("SIMILAR","Java","","","",college,"","","","","",0,0);
        var hits = find(unrelated,java);
        assertThat(hits).extracting(DiscoveryPage.Result::name).containsExactlyInAnyOrder("One","Thirty");
        assertThat(hits).allMatch(row -> row.sharedSkillCount()==0 &&
                row.compatibility().criteria().get("skills")==1.0 && !row.compatibility().criteria().containsKey("commonCount"));
        assertThat(hits.getFirst().compatibility().score()).isEqualTo(hits.getLast().compatibility().score());
    }

    @Test
    void profileCompatibilityUsesOnlySkillsAndGoals() {
        var common = Map.of("interests","Robotics","availability","Weekends","level.java","Expert",
                "level.python","Expert","level.docker","Expert");
        var owner = person("Owner","Java,Python,Docker",common,"Coding partners");
        var partner = person("Partner","Java,Python,Docker",common,"Coding partners");
        partner.setStudent(new StudentDetails(partner.getStudent().fields(),partner.getStudent().openTo(),List.of(),
                List.of(new StudentDetails.Project("Robot","Dashboard","Java,Python,Docker","","","Completed","Code")),List.of()));
        profiles.flush();
        var card = find(owner,query("SIMILAR","","")).getFirst();
        assertThat(card.confidence()).isEqualTo("MODERATE");
        var fit = card.compatibility();
        assertThat(fit.weights()).containsExactlyInAnyOrderEntriesOf(Map.of("skills",80d,"collaboration",20d));
        assertThat(fit.criteria()).hasSize(2).allSatisfy((key,value) -> assertThat(value).isEqualTo(1d));
        assertThat(fit.score()).isCloseTo(100d,within(1e-9));
    }

    @Test
    void interestsAndLearningDoNotChangeRankOrGrantSkills() {
        var owner = person("Owner","Java,JS,Git",Map.of("interests","JavaScript, JS, C++, Machine Learning, System design"));
        person("Partner","Java,JavaScript,Git",Map.of("interests","JS, C++, ML, system DESIGN",
                "learning","C++, ML"));
        person("Other","Java,JavaScript,Git",Map.of("interests","JavaScript, UI design"));
        var cards = find(owner,query("SIMILAR","",""));
        assertThat(cards).hasSize(2).allMatch(card -> card.compatibility().score()==80d);
        assertThat(cards.getFirst().compatibility().matching()).containsExactlyInAnyOrder("Java","JavaScript","Git");
        assertThat(find(owner,query("SIMILAR","C++",""))).isEmpty();
        assertThat(find(owner,query("SIMILAR","JS",""))).hasSize(2).allMatch(card -> card.compatibility().score()==80d);
    }

    @Test
    void halfTheGoalsAndThreeOfFourSkillsGiveSeventyPoints() {
        var owner = person("Owner","Git,Java,React,Docker",Map.of(),"Coding partners","Study partners");
        person("Partner","Git,Java,React,SQL",Map.of(),"Study partners","Mentorship");
        var fit = find(owner,query("SIMILAR","","")).getFirst().compatibility();
        assertThat(fit.criteria()).containsExactlyInAnyOrderEntriesOf(Map.of("skills",.75d,"collaboration",.5d));
        assertThat(fit.score()).isEqualTo(70d);
    }

    @Test
    void everyModeIgnoresAvailabilityLevelAndUnrelatedFieldsWhenScoring() {
        var owner = person("Owner","Java,Git,Docker",Map.of("availability","Weekends","branch","CSE",
                "goals","Engineering","learning","Kotlin","interests","Spring Boot","needs","React"),"Project collaboration");
        person("One","Git,Java,Docker,React",Map.of("interests","SpringBoot","availability","Weekends",
                "branch","CSE","level.java","Expert","goals","Engineering","learning","Kotlin","needs","Java"),
                "Project collaboration");
        person("Two","Git,Java,Docker,React",Map.of("interests","SpringBoot"),"Project collaboration");
        for (String mode : List.of("FOR_YOU","SIMILAR","PROJECT","CODING","STUDY","HACKATHON",
                "COMPLEMENTARY","MENTORSHIP","OPEN")) {
            var results=find(owner,query(mode,"",""));
            assertThat(results).as(mode).hasSize(2);
            var a=results.getFirst().compatibility();
            var b=results.getLast().compatibility();
            assertThat(a.criteria()).containsOnlyKeys("skills","collaboration");
            assertThat(a.weights()).isEqualTo(Map.of("skills",80d,"collaboration",20d));
            assertThat(a.criteria()).isEqualTo(b.criteria());
            assertThat(a.score()).isEqualTo(b.score());
            assertThat(a.reasons()).noneMatch(line -> line.contains("Available") || line.contains("Level specified"));
        }
    }

    @Test
    void smallShortlistKeepsTheBestScoreInsteadOfTheLargestRawOverlap() {
        var owner = person("Owner","Git,Java,React,SQL",Map.of(),"Coding partners");
        person("Many","Git,Java,React,SQL,Python,Rust,ReactJS,Docker,C",Map.of());
        var closer = person("Closer","Git,Java,React",Map.of(),"Coding partners");
        for (var mode : List.of("SIMILAR","FOR_YOU")) {
            var query = query(mode,"","");
            var comparison = scoring.prepare(owner,planner.plan(query));
            assertThat(candidates.candidates(owner,comparison,1)).containsExactly(closer);
            assertThat(find(owner,query).getFirst().developerKey()).isEqualTo(closer.getPublicId());
        }
        var direct = scoring.prepare(owner,planner.plan(query("SIMILAR","Java","")));
        assertThat(candidates.candidates(owner,direct,1)).containsExactly(closer);
    }

    @Test
    void pageOrderIsStableAndMinimumAppliesBeforePaging() {
        var a = person("Owner","Java",Map.of());
        for(int i=0;i<23;i++) person("Developer"+i,"Java",Map.of());
        var q = query("SIMILAR","","");
        var first = search.search(a.getAccountId(),q);
        var next = find(a,new DiscoveryQuery("SIMILAR",null,null,null,null,college,null,null,null,null,null,0,1));
        assertThat(first.hasNext()).isTrue();
        assertThat(next).hasSize(3).doesNotContainAnyElementsOf(first.results());
        assertThat(find(a,q)).isEqualTo(first.results());
        assertThat(find(a,new DiscoveryQuery("SIMILAR",null,null,null,null,college,null,null,null,null,null,100,0))).isEmpty();
    }

    @Test
    void complementaryStudentsSurviveMoreThanSixHundredClones() {
        var me = person("Viewer","Java,Git,SQL,Kotlin,Python",Map.of());
        for (int i=1; i<1000; i++) {
            var p = new Profile(new AccountIdentity("github",UUID.randomUUID().toString(),"Peer"+i,"peer"+i,null));
            p.replaceSkills(List.of("Java","Git","SQL","Kotlin",i%99==0 ? "React" : "Python"));
            p.setStudent(new StudentDetails(Map.of("college", college),List.of(),List.of(),List.of(),List.of()));
            profiles.save(p);
        }
        profiles.flush();
        var result = find(me,query("COMPLEMENTARY","",""));
        assertThat(result).hasSize(10).allMatch(row -> row.compatibility().complementary().contains("React"));
        assertThat(result).extracting(DiscoveryPage.Result::developerKey).doesNotHaveDuplicates();
    }

    @Test
    void roleIntentPutsAllSixQualifiedVolunteersBeforeStudyOnlyClones() {
        var me = person("Owner","Java,Git,SpringBoot",Map.of("needs","React"),"Project collaboration");
        for (int i=0; i<8; i++) person("Clone"+i,"Java,Git,SpringBoot",Map.of(),"Study partners");
        for (int i=0; i<2; i++) person("Study"+i,"Java,Git,React",Map.of(),"Study partners");
        for (int i=0; i<6; i++) person("Fit"+i, i<3?"React,JS,CSS":"React,Git,CSS",Map.of(),"Project collaboration");
        var first = find(me,query("PROJECT","","")).subList(0,6);
        assertThat(first).allMatch(row -> row.name().startsWith("Fit") && row.introduction()!=null
                && row.introduction().skill().equals("React"));
    }

    @Test
    void structuredGoalsAreSearchableAndMentorsComeBeforeOtherLearners() {
        var me=person("Viewer","Java",Map.of(),"Seeking mentorship");
        person("Learner","Java",Map.of(),"Seeking mentorship");
        person("Coach","React",Map.of(),"Offering mentorship","Internship opportunities");
        assertThat(find(me,query("MENTORSHIP","","")).getFirst().name()).isEqualTo("Coach");
        var keyword = new DiscoveryQuery("OPEN","internship","","","",college,"","","","","",0,0);
        assertThat(find(me,keyword)).extracting(DiscoveryPage.Result::name).containsExactly("Coach");
    }

    @Test
    void restoresPositiveFeedbackAndBatchesOnlyConsentedViews() {
        var viewer=person("Viewer","Java",Map.of());
        var peer=person("Peer","Java",Map.of());
        var key=peer.getPublicId();
        feedback.impressions(viewer.getAccountId(), List.of(key,key));
        assertThat(choices.findByViewerAndSubject(viewer.getPublicId(),key)).isEmpty();
        viewer.setStudent(new StudentDetails(Map.of("measureDiscovery","yes"),List.of(),List.of(),List.of(),List.of()));
        feedback.impressions(viewer.getAccountId(), List.of(key,key,viewer.getPublicId()));
        assertThat(choices.findByViewerAndSubject(viewer.getPublicId(),key).orElseThrow())
                .extracting("impressions").isEqualTo(1);
        for (String action : List.of("RELEVANT","HIDE","RESTORE")) feedback.apply(viewer.getAccountId(), key, action);
        assertThat(choices.findByViewerAndSubject(viewer.getPublicId(),key).orElseThrow().getPreference()).isOne();
    }
}
