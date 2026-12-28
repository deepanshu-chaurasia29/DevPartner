package dev.devpartner;

import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * These tests send sample requests through Spring Security and ProfileController.
 * <p>Responsibility — Check who can view or edit a profile and verify that invalid edits leave saved
 * skills unchanged. Verify matching usernames and private delivery of connection requests.
 */
@Transactional
@SpringBootTest(properties = {
        "GITHUB_CLIENT_ID=github-test", "GITHUB_CLIENT_SECRET=test-only",
        "GOOGLE_CLIENT_ID=google-test", "GOOGLE_CLIENT_SECRET=test-only"
})
class ProfileApiTest {
    @Autowired ClientRegistrationRepository clients;
    @Autowired ProfileRepository profiles;
    MockMvc mvc;

    @BeforeEach
    void setup(@Autowired WebApplicationContext context) {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    RequestPostProcessor github(String id) {
        return oauth2Login().clientRegistration(clients.findByRegistrationId("github"))
                .attributes(attributes -> {
                    attributes.put("sub", "test-" + id);
                    attributes.put("id", "test-" + id);
                    attributes.put("login", "coder");
                });
    }

    @Test
    void anonymousVisitorsOnlyGetProviderAvailability() throws Exception {
        mvc.perform(get("/api/session")).andExpect(status().isOk())
                .andExpect(jsonPath("$.user").doesNotExist())
                .andExpect(jsonPath("$.providers.google").value(true))
                .andExpect(jsonPath("$.providers.github").value(true))
                .andExpect(content().string(not(containsString("test-only"))));
        mvc.perform(put("/api/me/skills").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"skills\":[\"Java\"]}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/matches")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/connection-requests")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me/connections")).andExpect(status().isUnauthorized());
    }

    @ParameterizedTest
    @ValueSource(strings = {"github", "google"})
    void startsTheProviderFlowWithStateAndPkce(String provider) throws Exception {
        String target = provider.equals("github") ? "https://github.com/" : "https://accounts.google.com/";
        mvc.perform(get("http://127.0.0.1:5173/oauth2/authorization/" + provider))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", startsWith(target)))
                .andExpect(header().string("Location", containsString("state=")))
                .andExpect(header().string("Location", containsString("code_challenge_method=S256")))
                .andExpect(header().string("Location", containsString("5173")))
                .andExpect(header().string("Location", not(containsString("test-only"))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"github", "google"})
    void startsLoopbackLoginOnTheCallbackHostBeforeCreatingSession(String provider) throws Exception {
        mvc.perform(get("http://localhost:5173/oauth2/authorization/" + provider))
                .andExpect(redirectedUrl("http://127.0.0.1:5173/oauth2/authorization/" + provider))
                .andExpect(header().doesNotExist("Set-Cookie"));
    }

    @Test
    void rejectsUnsolicitedCallback() throws Exception {
        mvc.perform(get("/login/oauth2/code/github?code=test&state=unknown"))
                .andExpect(redirectedUrl("http://127.0.0.1:5173/?signin=session-expired"));
    }

    @Test
    void requiresCsrfForWritesAndLogout() throws Exception {
        mvc.perform(put("/api/me/skills").with(github("12")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"skills\":[\"Java\"]}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/logout").with(github("12"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/logout").with(github("12")).with(csrf())).andExpect(status().isNoContent());
    }

    @Test
    void preservesOrderAndSeparatesUsersAndProviders() throws Exception {
        mvc.perform(get("/api/session").with(github("23"))).andExpect(status().isOk());
        mvc.perform(put("/api/me/skills").with(github("23")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"skills":[" Java ", "JavaScript", "java", "SpringBoot", "HTML5", "CSS3"]}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills.length()").value(5))
                .andExpect(jsonPath("$.skills[0]").value("Java"))
                .andExpect(jsonPath("$.skills[1]").value("JavaScript"))
                .andExpect(jsonPath("$.skills[2]").value("SpringBoot"));
        mvc.perform(get("/api/session").with(github("23")))
                .andExpect(jsonPath("$.user.skills[4]").value("CSS3"))
                .andExpect(jsonPath("$.user.name").value("coder"))
                .andExpect(jsonPath("$.csrfToken").isNotEmpty());
        mvc.perform(get("/api/session").with(github("24")))
                .andExpect(jsonPath("$.user.skills").isEmpty());
        mvc.perform(get("/api/session").with(oidcLogin()
                        .clientRegistration(clients.findByRegistrationId("google"))
                        .idToken(t -> t.subject("test-23").claim("name", "Another user"))))
                .andExpect(jsonPath("$.user.name").value("Another user"))
                .andExpect(jsonPath("$.user.provider").value("google"))
                .andExpect(jsonPath("$.user.skills").isEmpty());
    }

    @Test
    void googleAndGithubUsersKeepIndependentSkillsEvenWithMatchingIds() throws Exception {
        var google = oidcLogin().clientRegistration(clients.findByRegistrationId("google"))
                .idToken(t -> t.subject("test-65").claim("name", "Second student"));
        mvc.perform(put("/api/me/skills").with(github("65")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"skills\":[\"Java\",\"SpringBoot\"]}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/me/skills").with(google).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"skills\":[\"JavaScript\"]}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/session").with(github("65")))
                .andExpect(jsonPath("$.user.skills.length()").value(2))
                .andExpect(jsonPath("$.user.skills[0]").value("Java"))
                .andExpect(jsonPath("$.user.skills[1]").value("SpringBoot"));
        mvc.perform(get("/api/session").with(google))
                .andExpect(jsonPath("$.user.name").value("Second student"))
                .andExpect(jsonPath("$.user.skills.length()").value(1))
                .andExpect(jsonPath("$.user.skills[0]").value("JavaScript"));
    }

    @Test
    void searchReturnsOtherAccountsWithFiveDistinctSharedSkills() throws Exception {
        var five = List.of("MatchLanguage", "MatchSQL", "MatchSpringBoot", "MatchC++", "MatchDocker");
        var six = List.of("MatchLanguage", "MatchSQL", "MatchSpringBoot", "MatchC++", "MatchDocker", "MatchGit");
        saveCandidate("github", "test-search-viewer", "viewer", six);
        saveCandidate("google", "test-search-six", null, six);
        saveCandidate("github", "test-search-five", "five-skills", five);
        saveCandidate("google", "test-search-five", null,
                List.of("MATCHLANGUAGE", "matchsql", "Match Spring Boot", "MatchC++", "MatchDocker", "Other"));
        saveCandidate("github", "test-search-four", "only-four",
                List.of("MatchLanguage", "MatchSQL", "MatchSpringBoot", "Match Spring Boot", "MatchC++", "[]"));
        saveCandidate("github", "test-search-unrelated", "unrelated", List.of("Other"));

        mvc.perform(get("/api/me/matches").with(github("search-viewer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].name").value("test-search-six display"))
                .andExpect(jsonPath("$[0].sharedSkillCount").value(6))
                .andExpect(jsonPath("$[1].sharedSkillCount").value(5))
                .andExpect(jsonPath("$[2].sharedSkillCount").value(5))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder(
                        "test-search-six display", "five-skills display", "test-search-five display")))
                .andExpect(jsonPath("$[*].username", hasItem("five-skills")))
                .andExpect(jsonPath("$[*].accountId").isEmpty())
                .andExpect(content().string(not(containsString("google:test-search-six"))));
        mvc.perform(get("/api/me/matches").with(github("search-four")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/me/matches").with(github("search-missing")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void deliversOneRequestAndCreatesAMutualConnection(boolean reciprocal) throws Exception {
        var ownSkills = List.of("JavaRequester", "DockerRequester", "SQLRequester", "GitRequester", "SpringBootRequester");
        var ownKey = saveCandidate("github", "test-sender", "sender-handle", ownSkills);
        var recipientKey = saveCandidate("google", "test-recipient", null,
                List.of("javaRequester", "DOCKERREQUESTER", "SQLRequester", "GitRequester", "springbootrequester"));
        var unrelatedKey = saveCandidate("github", "test-unrelated", "outsider", ownSkills.subList(0, 4));

        var recipient = oidcLogin().clientRegistration(clients.findByRegistrationId("google"))
                .idToken(token -> token.subject("test-recipient"));
        mvc.perform(get("/api/me/connection-requests").with(recipient))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(post("/api/me/connection-requests").with(github("sender"))
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(recipientKey)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/connection-requests").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(recipientKey)))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/connection-requests").with(github("sender")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(ownKey)))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/me/connection-requests").with(github("sender")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(unrelatedKey)))
                .andExpect(status().isConflict());

        mvc.perform(get("/api/me/matches").with(github("sender")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].developerKey").value(recipientKey.toString()))
                .andExpect(jsonPath("$[0].connectionState").value("AVAILABLE"));
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/me/connection-requests").with(github("sender")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(requestBody(recipientKey)))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/me/matches").with(github("sender")))
                .andExpect(jsonPath("$[0].connectionState").value("REQUEST_SENT"));
        mvc.perform(get("/api/me/connection-requests").with(recipient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].username").value("sender-handle"))
                .andExpect(jsonPath("$[0].name").value("sender-handle display"))
                .andExpect(content().string(not(containsString("github:test-sender"))));
        mvc.perform(get("/api/me/connection-requests").with(github("unrelated")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/me/connection-requests").with(github("sender")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        String acceptPath = "/api/me/connection-requests/" + ownKey + "/accept";
        mvc.perform(post(acceptPath).with(csrf())).andExpect(status().isUnauthorized());
        mvc.perform(post(acceptPath).with(recipient)).andExpect(status().isForbidden());
        mvc.perform(post(acceptPath).with(github("unrelated")).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(post("/api/me/connection-requests/" + recipientKey + "/accept")
                        .with(github("sender")).with(csrf()))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/me/connections").with(github("sender")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());

        if (reciprocal) {
            mvc.perform(post("/api/me/connection-requests").with(recipient).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(requestBody(ownKey)))
                    .andExpect(status().isNoContent());
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(acceptPath).with(recipient).with(csrf())).andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/me/connections").with(github("sender")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].developerKey").value(recipientKey.toString()))
                .andExpect(jsonPath("$[0].name").value("test-recipient display"));
        mvc.perform(get("/api/me/connections").with(recipient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].developerKey").value(ownKey.toString()))
                .andExpect(jsonPath("$[0].username").value("sender-handle"));
        mvc.perform(get("/api/me/connections").with(github("unrelated")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/me/connection-requests").with(recipient))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/me/connection-requests").with(github("sender")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        var newDeveloper = saveCandidate("github", "test-new-discovery", "new-developer", ownSkills);
        mvc.perform(get("/api/me/matches").with(github("sender")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].developerKey").value(newDeveloper.toString()))
                .andExpect(jsonPath("$[0].connectionState").value("AVAILABLE"));
        mvc.perform(get("/api/me/matches").with(recipient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].developerKey").value(newDeveloper.toString()))
                .andExpect(jsonPath("$[0].connectionState").value("AVAILABLE"));
    }

    @Test
    void rejectsAnInvitationWithoutCreatingAConnection() throws Exception {
        var skills = List.of("RejectJava", "RejectGit", "RejectLinux", "RejectDocker", "RejectPython");
        var senderKey = saveCandidate("github", "test-rejected-sender", "rejected-sender", skills);
        var recipientKey = saveCandidate("github", "test-rejected-recipient", "rejected-recipient", skills);
        String requestPath = "/api/me/connection-requests/" + senderKey;

        mvc.perform(post("/api/me/connection-requests").with(github("rejected-sender")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(recipientKey)))
                .andExpect(status().isNoContent());
        mvc.perform(post(requestPath + "/reject").with(github("rejected-recipient")))
                .andExpect(status().isForbidden());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post(requestPath + "/reject").with(github("rejected-recipient")).with(csrf()))
                    .andExpect(status().isNoContent());
        }
        mvc.perform(post(requestPath + "/accept").with(github("rejected-recipient")).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/me/connection-requests").with(github("rejected-recipient")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        for (String account : List.of("rejected-recipient", "rejected-sender")) {
            mvc.perform(get("/api/me/connections").with(github(account)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        }
        mvc.perform(get("/api/me/matches").with(github("rejected-sender")))
                .andExpect(jsonPath("$[0].connectionState").value("CLOSED"));
        mvc.perform(post("/api/me/connection-requests").with(github("rejected-sender")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(recipientKey)))
                .andExpect(status().isConflict());
    }

    private String requestBody(UUID recipientKey) {
        return "{\"recipientKey\":\"" + recipientKey + "\"}";
    }

    private UUID saveCandidate(String provider, String subject, String username, List<String> skills) {
        String name = (username == null ? subject : username) + " display";
        var candidate = new Profile(new AccountIdentity(provider, subject, name, username, null));
        candidate.replaceSkills(skills);
        return profiles.save(candidate).getPublicId();
    }

    @Test
    void preservesPunctuationInTechnologyNames() throws Exception {
        mvc.perform(put("/api/me/skills").with(github("43")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"skills":["C++","c++","C#","Node.js",".NET","CI/CD","C++17","UI_UX","Git-Hub"]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.skills").value(org.hamcrest.Matchers.contains(
                        "C++", "C#", "Node.js", ".NET", "CI/CD", "C++17", "UI_UX", "Git-Hub")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{", "}", "{}", "Java[]", "{Java}", "Spring Boot", "++", "#", "...", "🚀"})
    void rejectsInvalidSkillNamesWithoutChangingTheProfile(String invalid) throws Exception {
        mvc.perform(put("/api/me/skills").with(github("42")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"skills\":[\"HTML5\"]}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/me/skills").with(github("42")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"skills\":[\"Java\",\"" + invalid + "\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("skill name")));
        mvc.perform(get("/api/session").with(github("42")))
                .andExpect(jsonPath("$.user.skills.length()").value(1))
                .andExpect(jsonPath("$.user.skills[0]").value("HTML5"));
    }

    @Test
    void replacesSkillsAtomicallyAndRejectsEmptyOrMalformedUpdates() throws Exception {
        mvc.perform(get("/api/session").with(github("31"))).andExpect(status().isOk());
        for (String skill : new String[]{"Java", "Go"}) {
            mvc.perform(put("/api/me/skills").with(github("31")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"skills\":[\"" + skill + "\"]}")).andExpect(status().isOk());
        }
        for (String invalid : new String[]{"[]", "[null]", "[\"  \"]", "[\"Java,Go\"]",
                "[\"" + "x".repeat(41) + "\"]", "[ " + "\"a\",".repeat(30) + "\"b\"]"}) {
            mvc.perform(put("/api/me/skills").with(github("31")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"skills\":" + invalid + "}")).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/session").with(github("31")))
                .andExpect(jsonPath("$.user.skills.length()").value(1))
                .andExpect(jsonPath("$.user.skills[0]").value("Go"));
    }
}
