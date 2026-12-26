package dev.devpartner.service;

import dev.devpartner.model.AccountIdentity;
import dev.devpartner.repo.ProfileRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * These tests call ProfileService and read the saved profile back from PostgreSQL.
 * <p>Responsibility — Check that skill order survives edits and sign-ins and that a failed
 * transaction restores the previous list.
 */
@SpringBootTest
class ProfileServiceTest {
    @Autowired ProfileService profiles;
    @Autowired ProfileRepository repository;
    @Autowired TransactionTemplate transactions;

    @Test
    void usesOneProfileForAnOrderedListAcrossEditsAndSignIns() {
        var account = new AccountIdentity("google", "test-" + UUID.randomUUID(), "Student", null, null);
        try {
            profiles.signIn(account);
            assertThat(profiles.currentProfile(account).skills()).isEmpty();

            profiles.updateSkills(account, List.of("Java", "SpringBoot", " JAVA ", "C++", "C#"));
            assertThat(profiles.currentProfile(account).skills())
                    .containsExactly("Java", "SpringBoot", "C++", "C#");

            profiles.updateSkills(account, List.of("C++", "SpringBoot", "Java"));
            var returning = new AccountIdentity(account.provider(), account.subject(), "New name", null, null);
            profiles.signIn(returning);
            var stored = repository.findById(account.accountId()).orElseThrow();
            assertThat(stored.getDisplayName()).isEqualTo("New name");
            assertThat(stored.getSkills()).containsExactly("C++", "SpringBoot", "Java");
        } finally {
            repository.deleteById(account.accountId());
        }
    }

    @Test
    void rollbackRestoresOrderedSkillsAfterChangesAreFlushed() {
        var account = new AccountIdentity("github", "test-" + UUID.randomUUID(), "Student", "student", null);
        var original = List.of("Java", "JavaScript");
        try {
            profiles.signIn(account);
            profiles.updateSkills(account, original);
            transactions.executeWithoutResult(status -> {
                profiles.updateSkills(account, List.of("JavaScript", "SpringBoot"));
                repository.flush();
                status.setRollbackOnly();
            });

            assertThat(profiles.currentProfile(account).skills()).isEqualTo(original);
        } finally {
            repository.deleteById(account.accountId());
        }
    }
}
