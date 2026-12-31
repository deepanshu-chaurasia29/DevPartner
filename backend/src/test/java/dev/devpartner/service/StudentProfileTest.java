package dev.devpartner.service;

import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.*;
import dev.devpartner.exception.InvalidProfileException;
import dev.devpartner.model.*;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * These tests use independent student accounts and PostgreSQL transactions.
 * <p>Responsibility — Verify owner identity, validation, visibility and communication permissions below the UI.
 */
@SpringBootTest
@Transactional
class StudentProfileTest {
    @Autowired jakarta.persistence.EntityManager database;
    @Autowired AccountLoginService accounts;
    @Autowired StudentService students;
    @Autowired ProfileService profiles;
    @Autowired ProfileRepository repository;
    @Autowired ProfileDao dao;
    @Autowired StudentPolicy policy;
    @Autowired ProfileMediaService media;
    @Autowired ConnectionRequestRepository connections;
    @Autowired ChatService chat;

    private AccountIdentity student(String provider) {
        return new AccountIdentity(provider, "test-" + UUID.randomUUID(), "Student", null, null, "same@example.test", null);
    }

    private Profile login(AccountIdentity user) {
        return repository.findById(accounts.signIn(user)).orElseThrow();
    }

    private void connect(Profile a, Profile b) {
        var invite = new ConnectionRequest(a,b);
        invite.resolve(ConnectionRequest.Status.ACCEPTED);
        connections.saveAndFlush(invite);
    }

    @Test
    void normalizedSectionsSurviveReloadReorderingAndClearing() {
        var owner = login(student("github"));
        var id = owner.getAccountId();
        var data = policy.validate(new StudentDetails(Map.ofEntries(
                Map.entry("college","Campus"),Map.entry("branch","CSE"),Map.entry("degree","BTech"),
                Map.entry("university","City University"),Map.entry("admission","2023"),Map.entry("graduation","2027"),
                Map.entry("year","3"),Map.entry("semester","5"),Map.entry("cgpa","8.50"),
                Map.entry("languages","English"),Map.entry("programming","Java"),Map.entry("tools","Maven"),
                Map.entry("level.js","Advanced"),Map.entry("needs","SQL"),Map.entry("learning","JavaScript"),
                Map.entry("goals","Work in teams"),Map.entry("interests","Design"),Map.entry("availability","Weekends"),
                Map.entry("contactEmail","private@example.org"),Map.entry("measureDiscovery","yes")),
                List.of("Coding partners","Study partners"),
                List.of(new StudentDetails.Link("Portfolio","","https://example.org")),
                List.of(new StudentDetails.Project("App","Test project","Java","","","Completed","API")),
                List.of(new StudentDetails.Experience("Internship","Developer","Example","May","Web",""))));
        owner.replaceSkills(List.of("JS","C++","SpringBoot"));
        owner.setStudent(data);
        database.flush();
        database.clear();
        var stored = repository.findById(id).orElseThrow();
        assertThat(stored.getStudent()).isEqualTo(data);
        assertThat(stored.getSkills()).containsExactly("JS","C++","SpringBoot");
        assertThat(stored.matchingSkills()).containsExactly("c++","javascript","springboot");
        stored.setStudent(new StudentDetails(Map.of(),data.openTo().reversed(),List.of(),List.of(),List.of()));
        stored.replaceSkills(List.of("SpringBoot","JS"));
        database.flush();
        database.clear();
        var edited = repository.findById(id).orElseThrow();
        assertThat(edited.getSkills()).containsExactly("SpringBoot","JS");
        assertThat(edited.getStudent()).isEqualTo(new StudentDetails(Map.of(),data.openTo().reversed(),
                List.of(),List.of(),List.of()));
        edited.setStudent(StudentDetails.empty());
        database.flush();
        database.clear();
        assertThat(repository.findById(id).orElseThrow().getStudent()).isEqualTo(StudentDetails.empty());
    }

    @Test
    void linkingIsExplicitAndDoesNotMergeOrdinaryLoginsByEmail() {
        var first = student("github");
        var second = student("google");
        var owner = login(first);
        var other = login(second);
        assertThat(other.getPublicId()).isNotEqualTo(owner.getPublicId());
        assertThatThrownBy(() -> accounts.link(first.accountId(),first.loginKey(),second))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(accounts.providers(first.accountId())).containsExactly("github");
    }

    @Test
    void aLinkedProviderKeepsTheSameOwnerAfterDisconnectingTheOriginal() {
        var first = student("google");
        var second = student("github");
        var original = login(first);
        original.replaceSkills(List.of("Maven", "GitHub"));
        accounts.link(first.accountId(), first.loginKey(), second);
        assertThat(accounts.signIn(second)).isEqualTo(first.accountId());
        accounts.disconnect(first, "google", true);
        repository.flush();
        assertThat(login(second).getSkills()).containsExactly("Maven","GitHub");
        assertThat(login(first).getPublicId()).isNotEqualTo(original.getPublicId());
    }

    @Test
    void cannotRemoveLastLoginOrDisconnectWithoutConfirmation() {
        var first = student("github");
        login(first);
        assertThatThrownBy(() -> accounts.disconnect(first, "github", true)).isInstanceOf(ResponseStatusException.class);
        accounts.link(first.accountId(),first.loginKey(),student("google"));
        assertThatThrownBy(() -> accounts.disconnect(first, "google", false)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void skippingPersistsAndCannotBeRepeated() {
        var first = student("google");
        login(first);
        var skip = new StudentUpdate("skip",0L,null,null,null,null,null);
        students.update(first,skip);
        assertThat(login(first).getOnboarding()).isEqualTo("SKIPPED");
        assertThatThrownBy(() -> students.update(first, skip)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void onboardingReservesAUniqueCaseInsensitiveHandleAndKeepsSkillOrder() {
        var first = student("google");
        var second = student("github");
        login(first);
        login(second);
        String name = "coder_" + UUID.randomUUID().toString().substring(0,8);
        var request = new StudentUpdate("onboarding",0L,name,StudentDetails.empty(),List.of("Java","Maven"),null,null);
        var result = students.update(first, request);
        assertThat(result.skills()).containsExactly("Java","Maven");
        assertThat(result.onboarding()).isEqualTo("COMPLETE");
        assertThatThrownBy(() -> students.update(second, new StudentUpdate("onboarding",0L,name.toUpperCase(),
                StudentDetails.empty(),null,null,null))).isInstanceOf(InvalidProfileException.class);
    }

    @Test
    void restrictsPrivateFieldsAndPreventsDiscoveryOfPrivateProfiles() {
        var first = student("github");
        var second = student("google");
        var a = login(first);
        var b = login(second);
        var skills = List.of("Java","Git","Maven","C++","Redis");
        a.replaceSkills(skills);
        b.replaceSkills(skills);
        b.setStudent(new StudentDetails(Map.of("college","Test College","cgpa","8.5","contactEmail","private@example.test"),
                List.of(),List.of(),List.of(),List.of()));
        b.setPrivacy(new Privacy("members","private","connections","private","connections","connections","private","private"));
        var visitor = students.visit(first.accountId(), b.getPublicId());
        assertThat(visitor.student().fields()).containsOnlyKeys("college");
        assertThat(visitor.email()).isNull();
        assertThat(visitor.online()).isNull();
        assertThat(profiles.findMatches(first,0).getContent()).extracting(DeveloperMatch::developerKey).contains(b.getPublicId());
        b.setPrivacy(new Privacy("connections","private","connections","private","connections","connections","private","private"));
        assertThat(profiles.findMatches(first,0).getContent()).extracting(DeveloperMatch::developerKey).doesNotContain(b.getPublicId());
        connect(a,b);
        assertThat(students.visit(first.accountId(),b.getPublicId()).student().fields()).containsKey("cgpa");
    }

    @Test
    void bothFriendsSeeSavedNamesButEachControlsTheirOwnEmail() {
        var first = student("google");
        var second = student("github");
        var a = login(first);
        var b = login(second);
        var pending = login(student("google"));
        connect(a, b);
        connections.saveAndFlush(new ConnectionRequest(pending, b));
        var friends = new Privacy("connections","private","private","connections","connections","connections","private","private");
        var hidden = new Privacy("connections","private","private","private","connections","connections","private","private");
        b.setPrivacy(friends);
        a.setPrivacy(hidden);
        String handle = "dev_" + UUID.randomUUID().toString().substring(0,8);
        var details = new StudentDetails(Map.of("contactEmail","shared@example.test","cgpa","8.5"),
                List.of(),List.of(),List.of(),List.of());
        var edit = new UpdateProfileRequest("New Name", "", "", "", "", b.getRevision(), null);
        students.update(second, new StudentUpdate("personal",b.getRevision(),handle,details,null,null,edit));
        repository.flush();
        var visitor = students.visit(first.accountId(), b.getPublicId());
        assertThat(visitor.relationship()).isEqualTo("connected");
        assertThat(visitor.name()).isEqualTo("New Name");
        assertThat(visitor.username()).isEqualTo(handle);
        assertThat(visitor.email()).isEqualTo("shared@example.test");
        assertThat(visitor.student().fields()).doesNotContainKeys("cgpa","contactEmail");
        var reverse = students.visit(second.accountId(), a.getPublicId());
        assertThat(reverse.relationship()).isEqualTo("connected");
        assertThat(reverse.email()).isNull();
        assertThat(connections.findPartnerAccounts(b.getAccountId(), ConnectionRequest.Status.ACCEPTED))
                .containsExactly(a.getAccountId());
        assertThat(connections.findPartnerAccounts(a.getAccountId(), ConnectionRequest.Status.ACCEPTED))
                .containsExactly(b.getAccountId());
        assertThatThrownBy(() -> students.visit(pending.getAccountId(), b.getPublicId()))
                .isInstanceOf(ResponseStatusException.class);
        b.setPrivacy(hidden);
        assertThat(students.visit(first.accountId(), b.getPublicId()).email()).isNull();
        b.setPrivacy(new Privacy("private","private","private","private","connections","connections","private","private"));
        assertThatThrownBy(() -> students.visit(first.accountId(), b.getPublicId()))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void privateMessagingAndCallsAreBlockedEvenForAnAcceptedPartner() {
        var a = login(student("google"));
        var b = login(student("github"));
        connect(a,b);
        b.setPrivacy(new Privacy("members","private","private","private","private","private","private","private"));
        var output = mock(PrivateMessages.class);
        var ice = mock(VoiceIceService.class);
        when(ice.available()).thenReturn(true);
        var voice = new VoiceCallService(dao,connections,ice,output);
        UUID id = UUID.randomUUID();
        voice.signal(a.getAccountId(),"socket",new VoiceSignal(id, VoiceSignal.Action.INVITE,b.getPublicId(),null,null));
        verify(output).sendToSocket("socket","/queue/voice",VoiceEvent.state(id,"ERROR","CONNECTION_REQUIRED"));
        verifyNoMoreInteractions(output);
        assertThatThrownBy(() -> chat.send(a.getAccountId(), new SendChatMessage(b.getPublicId(),UUID.randomUUID(),"Hi")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void removingASkillAlsoHidesItsProficiencyFromVisitors() {
        var owner = login(student("google"));
        var peer = login(student("github"));
        owner.replaceSkills(List.of("JS","Rust"));
        owner.setStudent(policy.validate(new StudentDetails(Map.of("level.js","Advanced","level.rust","Expert"),
                List.of(),List.of(),List.of(),List.of())));
        assertThat(students.visit(peer.getAccountId(),owner.getPublicId()).student().fields())
                .containsEntry("level.rust","Expert");
        owner.replaceSkills(List.of("JavaScript"));
        database.flush();
        database.clear();
        assertThat(students.visit(peer.getAccountId(),owner.getPublicId()).student().fields())
                .containsEntry("level.javascript","Advanced").doesNotContainKey("level.rust");
        var saved = repository.findById(owner.getAccountId()).orElseThrow();
        saved.setStudent(saved.getStudent());
        database.flush();
        database.clear();
        var restored = repository.findById(owner.getAccountId()).orElseThrow();
        restored.replaceSkills(List.of("Rust"));
        assertThat(restored.getStudent().fields()).containsEntry("level.rust","Expert");
    }

    @Test
    void suspendedAccountsCannotReenterOrUseExistingConnections() {
        var login = student("github");
        var inactive = login(login);
        var active = login(student("google"));
        var pending = login(student("github"));
        connect(inactive,active);
        connections.saveAndFlush(new ConnectionRequest(inactive,pending));
        org.springframework.test.util.ReflectionTestUtils.setField(inactive,"accountStatus","SUSPENDED");
        database.flush();
        assertThat(connections.findPartners(active.getAccountId(), ConnectionRequest.Status.ACCEPTED)).isEmpty();
        assertThat(connections.findInbox(pending.getAccountId(), ConnectionRequest.Status.PENDING)).isEmpty();
        assertThatThrownBy(() -> chat.history(active.getAccountId(), inactive.getPublicId(),null))
                .isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> accounts.signIn(login)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void validatesEducationLinksAndAudienceChoices() {
        for (var fields : List.of(Map.of("cgpa","10.9"),Map.of("contactEmail","hello"),Map.of("graduation","2020","admission","2021"),
                Map.of("year","2","semester","7"),Map.of("unexpected","test"))) {
            assertThatThrownBy(() -> policy.validate(new StudentDetails(fields,List.of(),List.of(),List.of(),List.of())))
                    .isInstanceOf(InvalidProfileException.class);
        }
        for (String bad : List.of("https://github.com.example.org/example","javascript:void(0)","https://github.com@other.org/")) {
            var link = new StudentDetails.Link("GitHub","GitHub",bad);
            assertThatThrownBy(() -> policy.validate(new StudentDetails(Map.of(),List.of(),List.of(link),List.of(),List.of())))
                    .isInstanceOf(InvalidProfileException.class);
        }
        assertThatThrownBy(() -> policy.privacy(new Privacy("members","private","private","private","members",
                "members","private","private"))).isInstanceOf(InvalidProfileException.class);
    }

    @Test
    void rejectsAnInvalidPdfEvenWithTheRightExtension() {
        var p = login(student("google"));
        var fake = new MockMultipartFile("file","resume.pdf","application/pdf","%PDF-fake".getBytes());
        assertThatThrownBy(() -> media.save(p.getAccountId(),"resume",0L,fake)).isInstanceOf(InvalidProfileException.class);
        assertThat(p.hasResume()).isFalse();
    }
}
