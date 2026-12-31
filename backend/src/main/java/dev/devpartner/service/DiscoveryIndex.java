package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.model.Profile;
import dev.devpartner.repo.ProfileRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * This startup task prepares older profiles for discovery.
 * <p>Responsibility — Build missing search fields in small transactions and keep existing profile edits intact.
 */
@Component
@RequiredArgsConstructor
public class DiscoveryIndex implements ApplicationRunner {
    private final ProfileRepository profiles;
    private final TransactionTemplate transactions;

    public void run(ApplicationArguments arguments) {
        while (Boolean.TRUE.equals(transactions.execute(status -> {
            var batch = profiles.findFirst100BySearchTextIsNullOrderByAccountId();
            batch.forEach(Profile::rebuildSearchIndex);
            return batch.size() == 100;
        }))) {
            // Release the previous batch's locks before reading another.
        }
    }
}
