package dev.devpartner.repo;

import dev.devpartner.model.ProfilePhoto;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * A repository handles database operations through Spring Data JPA.
 * <p>Responsibility — Find, replace or remove a photo by the profile's public key.
 */
public interface ProfilePhotoRepository extends JpaRepository<ProfilePhoto, UUID> {}
