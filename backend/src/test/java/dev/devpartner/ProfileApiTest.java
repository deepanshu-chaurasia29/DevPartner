package dev.devpartner;

import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.ConnectionRequest;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ConnectionRequestRepository;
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

import java.util.ArrayList;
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
    @Autowired ConnectionRequestRepository invitations;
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
        mvc.perform(get("/ws/chat")).andExpect(status().isUnauthorized());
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
    void studentAndAccountWritesRequireAnAuthenticatedOwnerAndCsrf() throws Exception {
        mvc.perform(put("/api/me/student").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/student").with(github("student")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/me/accounts/google/link").with(github("student"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/accounts/github/disconnect").with(github("student"))).andExpect(status().isForbidden());
        mvc.perform(get("/api/profiles/" + UUID.randomUUID() + "/resume")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/me/files/cover").with(github("student"))).andExpect(status().isForbidden());
    }

    @Test
    void profileEditsNeedASessionAndCsrfAndRejectStaleChanges() throws Exception {
        String body = """
                {"name":"  Priya D'Souza  ","headline":"Java developer","location":"New Delhi",
                "bio":"Building APIs","learningGoal":"Learn Maven","revision":0}
                """;
        mvc.perform(put("/api/me/profile").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(put("/api/me/profile").with(github("edit")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/me/profile").with(github("edit")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Priya D'Souza"))
                .andExpect(jsonPath("$.revision").value(1)).andExpect(jsonPath("$.username").value("coder"));
        mvc.perform(put("/api/me/profile").with(github("edit")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("Priya", "Another")))
                .andExpect(status().isConflict());
        mvc.perform(put("/api/me/skills").with(github("edit")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"skills\":[\"Maven\",\"GitHub\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Priya D'Souza"));
        mvc.perform(get("/api/session").with(github("edit")))
                .andExpect(jsonPath("$.user.learningGoal").value("Learn Maven"))
                .andExpect(jsonPath("$.user.location").value("New Delhi"))
                .andExpect(jsonPath("$.user.headline").value("Java developer"));
        mvc.perform(get("/api/session").with(github("other")))
                .andExpect(jsonPath("$.user.name").value("coder")).andExpect(jsonPath("$.user.location").isEmpty());
    }

    @Test
    void invalidDetailsAndPhotosAreRejectedBeforeWriting() throws Exception {
        for (String fields : List.of("\"name\":\"   \"", "\"name\":\"123\"", "\"name\":\"<>\"",
                "\"name\":\"Name\",\"bio\":\"" + "a".repeat(401) + "\"",
                "\"name\":\"Name\",\"location\":\"<tag>\"",
                "\"name\":\"Name\",\"learningGoal\":\"" + "a".repeat(161) + "\"",
                "\"name\":\"Name\",\"headline\":\"" + "a".repeat(81) + "\"",
                "\"name\":\"Name\",\"photo\":\"https://example.org/file\"",
                "\"name\":\"Name\",\"photo\":\"data:image/jpeg;base64,SGVsbG8=\"")) {
            mvc.perform(put("/api/me/profile").with(github("invalid")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"revision\":0," + fields + "}"))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get("/api/session").with(github("invalid"))).andExpect(jsonPath("$.user.revision").value(0));
    }

    @Test
    void onlySignedInUsersCanReadAStoredPhotoAndOnlyItsOwnerCanRemoveIt() throws Exception {
        var output = new java.io.ByteArrayOutputStream();
        var image = new java.awt.image.BufferedImage(100, 100, java.awt.image.BufferedImage.TYPE_INT_RGB);
        javax.imageio.ImageIO.write(image, "jpeg", output);
        String photo = "data:image/jpeg;base64," + java.util.Base64.getEncoder().encodeToString(output.toByteArray());
        mvc.perform(put("/api/me/profile").with(github("photo")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Maya\",\"revision\":0,\"photo\":\"" + photo + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.avatar", startsWith("/api/photos/")));
        var owner = profiles.findById("github:test-photo").orElseThrow();
        var url = owner.getAvatarUrl();
        mvc.perform(get(url)).andExpect(status().isUnauthorized());
        String remove = "{\"name\":\"New name\",\"revision\":0,\"photo\":\"\"}";
        mvc.perform(put("/api/me/profile").with(github("other")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(remove)).andExpect(status().isOk());
        mvc.perform(get(url).with(github("other"))).andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG));
        mvc.perform(put("/api/me/profile").with(github("photo")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content(remove.replace(":0", ":1"))).andExpect(status().isOk()).andExpect(jsonPath("$.avatar").isEmpty());
        mvc.perform(get(url).with(github("other"))).andExpect(status().isNotFound());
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
    void personalisedSearchUsesSessionIdentityAndProtectsFeedback() throws Exception {
        saveCandidate("github","test-engine","viewer",List.of("Java"));
        var partner=saveCandidate("github","test-expert","expert",List.of("JavaScript"));
        String body="{\"mode\":\"PROJECT\",\"required\":\"JS\"}";
        mvc.perform(post("/api/me/discovery").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/me/discovery").with(github("engine")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.results[0].developerKey").value(partner.toString()))
                .andExpect(jsonPath("$.results[0].compatibility.matching[0]").value("JavaScript"))
                .andExpect(jsonPath("$.results[0].email").doesNotExist())
                .andExpect(content().string(not(containsString("github:test-expert"))));
        mvc.perform(post("/api/me/discovery/"+partner+"/SAVE").with(github("engine"))).andExpect(status().isForbidden());
        mvc.perform(post("/api/me/discovery/"+partner+"/WORKED").with(github("engine")).with(csrf()))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/me/discovery").with(github("engine")).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"mode\":\"OPEN\",\"minimum\":101}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsFractionalSearchFieldsInsteadOfTruncatingThem() throws Exception {
        saveCandidate("github", "test-whole", "viewer", List.of("Java"));
        for (String field : List.of("minimum", "page")) {
            mvc.perform(post("/api/me/discovery").with(github("whole")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{\"" + field + "\":0.5}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void pagesTiedMatchesInStablePublicKeyOrder() throws Exception {
        var skills = List.of("PageJava", "PageDocker", "PageSQL", "PageGit", "PageLinux");
        saveCandidate("github", "test-pager", "viewer", skills);
        var keys = new ArrayList<String>();
        for (int i = 0; i < 23; i++) {
            keys.add(saveCandidate("github", "page-" + i, "person" + i, skills).toString());
        }
        keys.sort(String::compareTo);
        for (int page : List.of(0, 1, 0)) {
            var result = mvc.perform(get("/api/me/matches").param("page", Integer.toString(page)).with(github("pager")))
                    .andExpect(status().isOk())
                    .andExpect(header().string("X-Has-Next", Boolean.toString(page == 0)));
            var expected = page == 0 ? keys.subList(0, 20) : keys.subList(20, 23);
            result.andExpect(jsonPath("$.length()").value(expected.size()));
            for (int i = 0; i < expected.size(); i++) {
                result.andExpect(jsonPath("$[" + i + "].developerKey").value(expected.get(i)));
            }
        }
        mvc.perform(get("/api/me/matches?page=-1").with(github("pager"))).andExpect(status().isBadRequest());
    }

    @Test
    void searchRanksByDistinctSharedSkillsAndIgnoresInvalidOrDuplicateTags() throws Exception {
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
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].name").value("test-search-six display"))
                .andExpect(jsonPath("$[0].sharedSkillCount").value(6))
                .andExpect(jsonPath("$[0].matchPercentage").value(100.0))
                .andExpect(jsonPath("$[1].sharedSkillCount").value(5))
                .andExpect(jsonPath("$[2].sharedSkillCount").value(5))
                .andExpect(jsonPath("$[3].sharedSkillCount").value(4))
                .andExpect(jsonPath("$[3].searchedSkillCount").value(6))
                .andExpect(jsonPath("$[3].matchPercentage").value(80.0))
                .andExpect(jsonPath("$[*].name", containsInAnyOrder(
                        "test-search-six display", "five-skills display", "test-search-five display", "only-four display")))
                .andExpect(jsonPath("$[*].username", hasItem("five-skills")))
                .andExpect(jsonPath("$[*].accountId").isEmpty())
                .andExpect(content().string(not(containsString("google:test-search-six"))));
        mvc.perform(get("/api/me/matches").with(github("search-four")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", containsInAnyOrder(
                        "viewer display", "test-search-six display", "five-skills display", "test-search-five display")))
                .andExpect(jsonPath("$[0].searchedSkillCount").value(4))
                .andExpect(jsonPath("$[0].matchPercentage").value(800.0 / 9));
        mvc.perform(get("/api/me/matches").with(github("search-missing")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void diceIsSymmetricAndExactlySixtyPercentSenderCoverageCanConnect() throws Exception {
        var first = saveCandidate("github", "test-ratio", "searcher",
                List.of("RatioSQL", "RatioJava", "RatioGit", "RatioRuby"));
        var second = saveCandidate("github", "test-more", "partner",
                List.of("ratiosql", "RatioJava", "RatioGit", "RatioCloud", "RatioDocker"));
        mvc.perform(get("/api/me/matches").with(github("ratio")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].developerKey").value(second.toString()))
                .andExpect(jsonPath("$[0].sharedSkillCount").value(3))
                .andExpect(jsonPath("$[0].searchedSkillCount").value(4))
                .andExpect(jsonPath("$[0].matchPercentage").value(600.0 / 9));
        mvc.perform(get("/api/me/matches").with(github("more")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchPercentage").value(600.0 / 9));
        mvc.perform(get("/api/profiles/" + first).with(github("more")))
                .andExpect(jsonPath("$.sharedSkillCount").value(3))
                .andExpect(jsonPath("$.searchedSkillCount").value(5))
                .andExpect(jsonPath("$.matchPercentage").value(600.0 / 9))
                .andExpect(jsonPath("$.relationship").value("available"));
        mvc.perform(get("/api/profiles/" + second).with(github("ratio")))
                .andExpect(jsonPath("$.matchPercentage").value(600.0 / 9))
                .andExpect(jsonPath("$.relationship").value("available"));
        mvc.perform(post("/api/me/connection-requests").with(github("more")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(first)))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/me/connection-requests/" + second + "/accept").with(github("ratio")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/profiles/" + first).with(github("more")))
                .andExpect(jsonPath("$.relationship").value("connected"))
                .andExpect(jsonPath("$.matchPercentage").value(600.0 / 9));
    }

    @Test
    void fourOfSevenIsVisibleOnTheProfileButCannotStartAConnection() throws Exception {
        var skills = List.of("RatioA","RatioB","RatioC","RatioD","RatioE","RatioF","RatioG");
        var owner = saveCandidate("github", "test-seven", "seven", skills);
        var other = saveCandidate("github", "test-four", "four", skills.subList(0,4));
        mvc.perform(get("/api/me/matches").with(github("seven")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].connectionState").value("VIEW"))
                .andExpect(jsonPath("$[0].confidence").value("MODERATE"));
        mvc.perform(get("/api/profiles/" + other).with(github("seven")))
                .andExpect(jsonPath("$.matchPercentage").value(800.0 / 11))
                .andExpect(jsonPath("$.relationship").value("unmatched"));
        mvc.perform(get("/api/profiles/" + owner).with(github("seven")))
                .andExpect(jsonPath("$.matchPercentage").doesNotExist());
        mvc.perform(post("/api/me/connection-requests").with(github("seven")).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(requestBody(other)))
                .andExpect(status().isConflict());
    }

    @Test
    void oneValidSkillIsDiscoverableWithLowConfidenceButAnEmptyListCannotSearch() throws Exception {
        var solo = saveCandidate("github", "test-solo", "solo", List.of("SoloLang"));
        saveCandidate("github", "test-empty", "empty", List.of());
        saveCandidate("google", "test-extras", "extras", List.of("SoloLang", "Extras"));
        mvc.perform(get("/api/me/matches").with(github("solo")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].matchPercentage").value(200.0 / 3))
                .andExpect(jsonPath("$[0].confidence").value("LOW"));
        mvc.perform(get("/api/me/matches").with(github("empty")))
                .andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/api/profiles/" + solo).with(github("empty")))
                .andExpect(jsonPath("$.matchPercentage").doesNotExist())
                .andExpect(jsonPath("$.relationship").value("unmatched"));
    }

    @ParameterizedTest
    @ValueSource(booleans = { false, true })
    void deliversOneRequestAndCreatesAMutualConnection(boolean reciprocal) throws Exception {
        var ownSkills = List.of("JavaRequester", "DockerRequester", "SQLRequester", "GitRequester", "SpringBootRequester");
        var ownKey = saveCandidate("github", "test-sender", "sender-handle", ownSkills);
        var recipientKey = saveCandidate("google", "test-recipient", null,
                List.of("javaRequester", "DOCKERREQUESTER", "SQLRequester", "GitRequester", "springbootrequester"));
        var unrelatedKey = saveCandidate("github", "test-unrelated", "outsider", ownSkills.subList(0, 2));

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
            mvc.perform(get("/api/me/matches").with(recipient))
                    .andExpect(jsonPath("$[0].connectionState").value("INCOMING"));
            mvc.perform(post("/api/me/connection-requests").with(recipient).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(requestBody(ownKey)))
                    .andExpect(status().isConflict());
            mvc.perform(get("/api/me/connection-requests").with(github("sender")))
                    .andExpect(jsonPath("$").isEmpty());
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
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].developerKey").value(unrelatedKey.toString()))
                .andExpect(jsonPath("$[1].connectionState").value("VIEW"))
                .andExpect(jsonPath("$[0].developerKey").value(newDeveloper.toString()))
                .andExpect(jsonPath("$[0].connectionState").value("AVAILABLE"));
        mvc.perform(get("/api/me/matches").with(recipient))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].developerKey").value(unrelatedKey.toString()))
                .andExpect(jsonPath("$[1].connectionState").value("VIEW"))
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
    void rejectingOldCrossedInvitationsPreventsALateAcceptance() throws Exception {
        var skills = List.of("Java", "SQL", "Git", "C++", "Rust");
        var one = saveCandidate("github", "test-one", "one", skills);
        var two = saveCandidate("github", "test-two", "two", skills);
        var a = profiles.findByPublicId(one).orElseThrow();
        var b = profiles.findByPublicId(two).orElseThrow();
        invitations.save(new ConnectionRequest(a, b));
        invitations.save(new ConnectionRequest(b, a));
        mvc.perform(post("/api/me/connection-requests/" + one + "/reject").with(github("two")).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/me/connection-requests/" + two + "/accept").with(github("one")).with(csrf()))
                .andExpect(status().isConflict());
        for (String id : List.of("one", "two")) {
            mvc.perform(get("/api/me/connections").with(github(id))).andExpect(jsonPath("$").isEmpty());
            mvc.perform(get("/api/me/connection-requests").with(github(id))).andExpect(jsonPath("$").isEmpty());
        }
    }

    @Test
    void staleEditorsMustReviewTheSavedSkillsBeforeReplacingThem() throws Exception {
        saveCandidate("github", "test-tabs", "tabs", List.of("Java", "Rust"));
        for (String stale : List.of("{\"skills\":[\"Go\"]}", "{\"skills\":[\"Go\"],\"originalSkills\":[\"Java\"]}")) {
            mvc.perform(put("/api/me/skills").with(github("tabs")).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content(stale))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.current.skills[1]").value("Rust"));
        }
        mvc.perform(get("/api/session").with(github("tabs"))).andExpect(jsonPath("$.user.skills[1]").value("Rust"));
    }

    @Test
    void replacesSkillsAtomicallyAndRejectsEmptyOrMalformedUpdates() throws Exception {
        mvc.perform(get("/api/session").with(github("31"))).andExpect(status().isOk());
        String original = "[]";
        for (String skill : new String[]{"Java", "Go"}) {
            mvc.perform(put("/api/me/skills").with(github("31")).with(csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"skills\":[\"" + skill + "\"],\"originalSkills\":" + original + "}"))
                    .andExpect(status().isOk());
            original = "[\"" + skill + "\"]";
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
