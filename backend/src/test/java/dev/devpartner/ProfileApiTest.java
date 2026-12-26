package dev.devpartner;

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

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * These tests send sample requests through Spring Security and ProfileController.
 * <p>Responsibility — Check who can view or edit a profile and verify that invalid edits leave saved
 * skills unchanged.
 */
@Transactional
@SpringBootTest(properties = {
        "GITHUB_CLIENT_ID=github-test", "GITHUB_CLIENT_SECRET=test-only",
        "GOOGLE_CLIENT_ID=google-test", "GOOGLE_CLIENT_SECRET=test-only"
})
class ProfileApiTest {
    @Autowired ClientRegistrationRepository clients;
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
    }

    @ParameterizedTest
    @ValueSource(strings = {"github", "google"})
    void startsTheProviderFlowWithStateAndPkce(String provider) throws Exception {
        String target = provider.equals("github") ? "https://github.com/" : "https://accounts.google.com/";
        mvc.perform(get("/oauth2/authorization/" + provider))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", startsWith(target)))
                .andExpect(header().string("Location", containsString("state=")))
                .andExpect(header().string("Location", containsString("code_challenge_method=S256")))
                .andExpect(header().string("Location", containsString("5173")))
                .andExpect(header().string("Location", not(containsString("test-only"))));
    }

    @Test
    void rejectsUnsolicitedCallback() throws Exception {
        mvc.perform(get("/login/oauth2/code/github?code=test&state=unknown"))
                .andExpect(redirectedUrl("http://127.0.0.1:5173/?signin=failed"));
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
