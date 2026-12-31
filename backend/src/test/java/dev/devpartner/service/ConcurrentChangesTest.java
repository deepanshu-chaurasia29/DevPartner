package dev.devpartner.service;

import dev.devpartner.exception.StaleSkillsException;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * These tests make two real transactions start at the same time.
 * <p>Responsibility — Check that one invitation or edit wins and the other user gets a conflict.
 */
@SpringBootTest
class ConcurrentChangesTest {
    private static final List<String> SKILLS = List.of("Java", "Git", "SpringBoot", "C++", "Docker");
    @Autowired ProfileService profiles;
    @Autowired ProfileRepository accounts;
    @Autowired ConnectionRequestService connections;
    @Autowired ConnectionRequestRepository requests;

    @Test
    void oppositeInvitationsCreateJustOnePendingRequest() throws Exception {
        var first = account();
        var second = account();
        try {
            profiles.updateSkills(first, SKILLS, List.of());
            profiles.updateSkills(second, SKILLS, List.of());
            var firstKey = accounts.findById(first.accountId()).orElseThrow().getPublicId();
            var secondKey = accounts.findById(second.accountId()).orElseThrow().getPublicId();
            race(() -> connections.send(first, secondKey), () -> connections.send(second, firstKey));
            assertThat(connections.inbox(first).size() + connections.inbox(second).size()).isOne();
            assertThat(connections.connections(first)).isEmpty();
        } finally {
            requests.findBySender_AccountIdAndRecipient_AccountId(first.accountId(), second.accountId())
                    .ifPresent(requests::delete);
            requests.findBySender_AccountIdAndRecipient_AccountId(second.accountId(), first.accountId())
                    .ifPresent(requests::delete);
            accounts.deleteAllById(List.of(first.accountId(), second.accountId()));
        }
    }

    @Test
    void simultaneousEditsCannotBothReplaceTheSameSnapshot() throws Exception {
        var user = account();
        try {
            profiles.updateSkills(user, SKILLS, List.of());
            race(() -> profiles.updateSkills(user, List.of("Rust"), SKILLS),
                    () -> profiles.updateSkills(user, List.of("Go"), SKILLS));
            assertThat(profiles.currentProfile(user).skills()).isIn(List.of("Rust"), List.of("Go"));
        } finally {
            accounts.deleteById(user.accountId());
        }
    }

    private AccountIdentity account() {
        return new AccountIdentity("github", "test-" + UUID.randomUUID(), "Student", "student", null);
    }

    private void race(Runnable first, Runnable second) throws Exception {
        var start = new CyclicBarrier(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var left = pool.submit(() -> attempt(start, first));
            var right = pool.submit(() -> attempt(start, second));
            assertThat(List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("saved", "conflict");
        }
    }

    private String attempt(CyclicBarrier start, Runnable action) throws Exception {
        start.await(5, TimeUnit.SECONDS);
        try {
            action.run();
            return "saved";
        } catch (StaleSkillsException e) {
            return "conflict";
        } catch (ResponseStatusException e) {
            assertThat(e.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            return "conflict";
        }
    }
}
