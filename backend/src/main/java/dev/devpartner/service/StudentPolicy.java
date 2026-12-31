package dev.devpartner.service;

import dev.devpartner.exception.InvalidProfileException;
import dev.devpartner.model.Privacy;
import dev.devpartner.model.SkillIds;
import dev.devpartner.model.StudentDetails;
import dev.devpartner.model.StudentDetails.*;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.Year;
import java.util.*;

/**
 * A profile policy checks student-provided details.
 * <p>Responsibility — Validate academic ranges, supported choices, links and list sizes before saving any section.
 */
@Component
public class StudentPolicy {
    private static final Set<String> FIELDS = Set.of("languages","college","university","degree","branch","admission",
            "graduation","year","semester","cgpa","programming","tools","learning","goals","interests","contactEmail",
            "needs","availability","measureDiscovery");
    static final List<String> PROFICIENCY = List.of("Beginner","Intermediate","Advanced","Expert");
    static final Set<String> AVAILABILITY = Set.of("Weekdays","Evenings","Weekends","Flexible");
    static final Set<String> COLLABORATION_GOALS = Set.of("Project collaboration","Hackathon teammates","Coding partners",
            "Study partners","Internship opportunities","Job opportunities","Startup collaboration","Mentorship","Offering mentorship","Seeking mentorship",
            "Research collaboration","Open-source contributions");
    private static final Set<String> TYPES = Set.of("Internship","Work experience","Certification","Hackathon",
            "Award or achievement","Research publication","Position of responsibility");
    private static final Map<String,String> DOMAINS = Map.ofEntries(
            Map.entry("LinkedIn","linkedin.com"), Map.entry("GitHub","github.com"), Map.entry("LeetCode","leetcode.com"),
            Map.entry("Codeforces","codeforces.com"), Map.entry("CodeChef","codechef.com"),
            Map.entry("GeeksforGeeks","geeksforgeeks.org"), Map.entry("HackerRank","hackerrank.com"),
            Map.entry("HackerEarth","hackerearth.com"), Map.entry("AtCoder","atcoder.jp"), Map.entry("Kaggle","kaggle.com"),
            Map.entry("Unstop","unstop.com"), Map.entry("Portfolio",""), Map.entry("Custom",""));

    public String handle(String input) {
        var value = clean(input, 30).toLowerCase(Locale.ROOT);
        if (!value.matches("[a-z][a-z0-9_-]{2,29}")) throw invalid("Use 3–30 characters for your username. Start with a letter, then use letters, digits, _ or -.");
        return value;
    }

    public Privacy privacy(Privacy p) {
        if (p == null) throw invalid("Select privacy settings.");
        for (String value : Arrays.asList(p.visibility(), p.resume(), p.cgpa(), p.contact(), p.online(), p.lastSeen())) {
            if (value == null || !Set.of("members","connections","private").contains(value)) throw invalid("Choose a valid audience.");
        }
        for (String value : Arrays.asList(p.messages(), p.calls())) {
            if (!"connections".equals(value) && !"private".equals(value)) throw invalid("Choose connections or nobody.");
        }
        return p;
    }

    public StudentDetails validate(StudentDetails input) {
        if (input == null || input.fields() == null) throw invalid("Include your student details.");
        var fields = new LinkedHashMap<String,String>();
        if (input.fields().size() > 55) throw invalid("Too many profile fields.");
        input.fields().forEach((key, raw) -> {
            if (key.startsWith("level.") && key.length() <= 46 && SkillIds.valid(key.substring(6))) {
                String value = clean(raw, 16);
                if (!value.isEmpty()) {
                    if (!PROFICIENCY.contains(value)) throw invalid("Choose a skill level.");
                    fields.put("level." + SkillIds.id(key.substring(6)), value);
                }
                return;
            }
            if (!FIELDS.contains(key)) throw invalid("Unknown profile field.");
            String value = clean(raw, Set.of("goals","learning","interests","tools","programming").contains(key) ? 300 : 120);
            if (value.isEmpty()) return;
            if (key.equals("availability") && !AVAILABILITY.contains(value)) {
                throw invalid("Choose a valid availability.");
            }
            if (key.equals("measureDiscovery") && !value.equals("yes")) throw invalid("Choose a valid measurement setting.");
            fields.put(key, value);
        });
        int now = Year.now().getValue();
        if (fields.containsKey("contactEmail") && !fields.get("contactEmail").matches(
                "[A-Za-z0-9_+.%'-]+@[A-Za-z0-9-]+(?:[.][A-Za-z0-9-]+)+")) {
            throw invalid("Enter a valid contact email address.");
        }
        int admission = number(fields, "admission", 1950, now + 1);
        int graduation = number(fields, "graduation", 1950, now + 15);
        if (graduation > 0 && admission > graduation) throw invalid("Graduation cannot be before admission.");
        int year = number(fields, "year", 1, 10);
        int semester = number(fields, "semester", 1, 20);
        if (semester > 0 && year > 0 && (semester + 1) / 2 != year) throw invalid("Check the study year and semester.");
        if (fields.containsKey("cgpa") && !fields.get("cgpa").matches("(?:[0-9](?:\\.[0-9]{1,2})?|10(?:\\.0{1,2})?)")) {
            throw invalid("Enter CGPA between 0 and 10 with up to two decimal places.");
        }
        var badges = limited(input.openTo(), COLLABORATION_GOALS.size());
        if (!COLLABORATION_GOALS.containsAll(badges) || Set.copyOf(badges).size() != badges.size()) throw invalid("Choose valid Open to options.");
        var links = limited(input.links(), 30).stream().map(this::link).toList();
        var projects = limited(input.projects(), 25).stream().map(this::project).toList();
        var experience = limited(input.experience(), 40).stream().map(this::experience).toList();
        return new StudentDetails(fields, badges, links, projects, experience);
    }

    private Link link(Link link) {
        String site = required(link.platform(), 30);
        if (!DOMAINS.containsKey(site)) throw invalid("Choose a supported platform.");
        String label = site.equals("Custom") ? required(link.label(), 50) : site;
        return new Link(site, label, url(required(link.url(), 500), DOMAINS.get(site)));
    }

    private Project project(Project project) {
        var status = required(project.status(), 25);
        if (!Set.of("Planning","In progress","Completed","On hold").contains(status)) throw invalid("Choose a project status.");
        return new Project(required(project.name(),100), clean(project.description(),700), clean(project.technologies(),250),
                url(project.repository(),"github.com"), url(project.demo(),""), status, clean(project.contribution(),400));
    }

    private Experience experience(Experience item) {
        String type = required(item.type(),50);
        if (!TYPES.contains(type)) throw invalid("Select an experience category.");
        return new Experience(type, required(item.title(),120), clean(item.organization(),120),
                clean(item.date(),60), clean(item.description(),600), url(item.url(),""));
    }

    private String url(String raw, String domain) {
        var text = clean(raw,500);
        if (text.isEmpty()) return "";
        try {
            var uri = URI.create(text);
            String host = uri.getHost();
            if (host != null && "https".equalsIgnoreCase(uri.getScheme()) && uri.getUserInfo() == null
                    && host.contains(".") && (domain.isEmpty() || host.equalsIgnoreCase(domain)
                    || host.toLowerCase(Locale.ROOT).endsWith("." + domain))) return uri.toASCIIString();
        } catch (IllegalArgumentException ignored) { /* Return the same safe hint for malformed URLs. */ }
        throw invalid("Enter an HTTPS link" + (domain.isEmpty() ? "." : " on " + domain + "."));
    }

    private int number(Map<String,String> input, String key, int min, int max) {
        var value = input.get(key);
        if (value == null) return 0;
        int number = value.matches("[0-9]{1,4}") ? Integer.parseInt(value) : -1;
        if (number < min || number > max) throw invalid("Choose a value for " + key + " between " + min + " and " + max + ".");
        return number;
    }

    private String required(String raw, int limit) {
        String text = clean(raw, limit);
        if (text.isEmpty()) throw invalid("Fill in each required field.");
        return text;
    }

    private String clean(String raw, int limit) {
        var text = raw == null ? "" : raw.strip();
        if (text.length() > limit || text.matches("(?s).*[<>\\p{Cs}\\x{202a}-\\x{202e}\\x{2066}-\\x{2069}].*")
                || text.codePoints().anyMatch(c -> Character.isISOControl(c) && c != '\n')
                || (!text.isEmpty() && text.codePoints().noneMatch(Character::isLetterOrDigit))) {
            throw invalid("Use readable text within " + limit + " characters. Leave out angle brackets and control characters.");
        }
        return text;
    }

    private <T> List<T> limited(List<T> list, int limit) {
        if (list == null || list.size() > limit || list.stream().anyMatch(Objects::isNull)) {
            throw invalid("Include a valid list of up to " + limit + " entries.");
        }
        return list;
    }

    private InvalidProfileException invalid(String message) { return new InvalidProfileException(message); }
}
