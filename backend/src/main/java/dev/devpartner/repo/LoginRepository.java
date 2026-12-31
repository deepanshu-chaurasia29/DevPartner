package dev.devpartner.repo;

import dev.devpartner.model.LoginIdentity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

/**
 * This repository reads verified login identities.
 * <p>Responsibility — Find the owner of a login and list that owner's sign-in methods.
 */
public interface LoginRepository extends JpaRepository<LoginIdentity, String> {
    List<LoginIdentity> findAllByOwnerId(String ownerId);
}
