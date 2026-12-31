package dev.devpartner;

import dev.devpartner.dao.DiscoveryDao;
import dev.devpartner.dto.DiscoveryPage;
import dev.devpartner.dto.DiscoveryQuery;
import dev.devpartner.model.*;
import dev.devpartner.repo.LoginRepository;
import dev.devpartner.repo.ProfileRepository;
import dev.devpartner.service.*;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/**
 * This local tool creates fictional students for manual matching tests.
 * <p>Responsibility — Validate the examples, save them through JPA and verify the normal discovery results.
 */
@Configuration(proxyBeanMethods = false)
@EnableAutoConfiguration
@Import({DiscoveryDao.class, DiscoveryService.class, CompatibilityService.class, RankingWeights.class,
        SearchPlanner.class, StudentPolicy.class, SkillPolicy.class})
public class MatchingSamples {
    private static final String CAMPUS = "Demo Campus";
    private static final String PROVIDER = "sample";
    private static final String PREFIX = "discovery-v1-";
    private final ProfileRepository profiles;
    private final LoginRepository logins;
    private final StudentPolicy students;
    private final SkillPolicy skills;
    private final DiscoveryService discovery;

    MatchingSamples(ProfileRepository profiles, LoginRepository logins, StudentPolicy students,
                    SkillPolicy skills, DiscoveryService discovery) {
        this.profiles = profiles;
        this.logins = logins;
        this.students = students;
        this.skills = skills;
        this.discovery = discovery;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !Set.of("preview", "add", "hide", "verify").contains(args[0])) {
            throw new IllegalArgumentException("Choose preview, add, hide or verify.");
        }
        var rows = Files.readAllLines(Path.of("tools/matching-students.tsv")).stream().skip(1)
                .filter(line -> !line.isBlank()).map(line -> line.split("\t", -1)).toList();
        var boot = new SpringApplicationBuilder(MatchingSamples.class).web(WebApplicationType.NONE)
                .initializers(context -> {
                    String url = context.getEnvironment().getRequiredProperty("spring.datasource.url");
                    if (!url.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1):5432/devpartner")) {
                        throw new IllegalStateException("Samples require the local devpartner database.");
                    }
                });
        try (var app = boot.run("--spring.jpa.hibernate.ddl-auto=validate", "--spring.main.banner-mode=off",
                "--logging.level.root=WARN", "--spring.sql.init.mode=never")) {
            var tool = app.getBean(MatchingSamples.class);
            var tx = app.getBean(TransactionTemplate.class);
            tx.executeWithoutResult(status -> {
                tool.run(args[0], rows);
                if (args[0].equals("preview")) status.setRollbackOnly();
            });
            System.out.println("Completed " + args[0] + (args[0].equals("preview") ? " (rolled back)" : ""));
        }
    }

    private void run(String action, List<String[]> rows) {
        boolean hide = action.equals("hide");
        var handles = new HashSet<String>();
        int inserted = 0;
        for (String[] row : rows) {
            if (row.length != 12) throw new IllegalArgumentException("Expected 12 sample fields.");
            String handle = students.handle(row[0]);
            if (!handle.startsWith("demo_") || !handles.add(handle)) throw new IllegalArgumentException(handle);
            var identity = new AccountIdentity(PROVIDER, PREFIX + handle, row[1] + " (Demo)", handle, null);
            String id = identity.accountId();
            var saved = profiles.findById(id);
            if (!logins.findAllByOwnerId(id).isEmpty() || profiles.existsByHandleAndAccountIdNot(handle, id)) {
                throw new IllegalStateException("Reserved sample handle is in use: " + handle);
            }
            if (saved.isEmpty()) {
                if (hide) continue;
                if (action.equals("verify")) throw new IllegalStateException("Missing " + handle);
                profiles.save(create(identity, row));
                inserted++;
            } else {
                var p = saved.get();
                if (!PROVIDER.equals(p.getProvider()) || !handle.equals(p.getUsername())
                        || !CAMPUS.equals(p.getStudent().fields().get("college"))) {
                    throw new IllegalStateException("Unexpected owner for " + handle);
                }
                if (!action.equals("verify")) p.setPrivacy(visibility(hide));
            }
        }
        profiles.flush();
        System.out.printf("Sample profiles %d, newly created %d%n", handles.size(), inserted);
        if (!hide) verify(handles);
    }

    private Profile create(AccountIdentity identity, String[] row) {
        var p = new Profile(identity);
        p.setHandle(identity.username());
        p.editDetails(identity.displayName(), row[2], "", "Fictional profile for local matching tests.", "");
        p.replaceSkills(skills.normalize(Arrays.asList(row[4].split(","))));
        var fields = Map.of("college", CAMPUS, "branch", row[3], "degree", "B.Tech",
                "interests", row[6], "needs", row[7], "learning", row[8]);
        List<StudentDetails.Project> projects = row[9].isBlank() ? List.of() : List.of(
                new StudentDetails.Project(row[9], "", row[10], "", "", "Completed", row[11]));
        p.setStudent(students.validate(new StudentDetails(fields, Arrays.asList(row[5].split(",")),
                List.of(), projects, List.of())));
        p.setPrivacy(visibility(false));
        p.finishOnboarding(false);
        return p;
    }

    private Privacy visibility(boolean hide) {
        return students.privacy(new Privacy(hide ? "private" : "members", "private", "private", "private",
                "private", "private", "private", "private"));
    }

    // Compare only synthetic students. No browser identity, real account or live OAuth session is needed.
    private Map<String, DiscoveryPage.Result> results(String mode, String required, Set<String> handles) {
        var query = new DiscoveryQuery(mode, "", required, "", "", CAMPUS, "", "", "", "", "", 0, 0);
        var output = new LinkedHashMap<String, DiscoveryPage.Result>();
        for (var card : discovery.search(PROVIDER + ":" + PREFIX + "demo_aarav", query).results()) {
            if (handles.contains(card.username())) output.put(card.username(), card);
        }
        return output;
    }

    private void verify(Set<String> handles) {
        var all = results("OPEN", "", handles);
        if (all.size() != handles.size()-1 || all.containsKey("demo_aarav")) {
            throw new IllegalStateException("Unexpected sample visibility.");
        }
        var similar = results("SIMILAR", "", handles);
        var react = results("SIMILAR", "ReactJS", handles);
        if (similar.containsKey("demo_om") || !react.containsKey("demo_sia") || react.containsKey("demo_ved")) {
            throw new IllegalStateException("Check skill requirements and interests.");
        }
        for (var card : similar.values()) {
            var fit = card.compatibility();
            if (!fit.weights().equals(Map.of("skills", 80d, "collaboration", 20d))
                    || !fit.criteria().keySet().equals(Set.of("skills","collaboration"))) {
                throw new IllegalStateException("Unexpected score factors.");
            }
            System.out.printf(Locale.ROOT, "%s shared=%d confidence=%s score=%.2f%n",
                    card.username(), card.sharedSkillCount(), card.confidence(), fit.score());
        }
        System.out.printf("Open=%d Similar=%d React=%d%n", all.size(), similar.size(), react.size());
    }
}
