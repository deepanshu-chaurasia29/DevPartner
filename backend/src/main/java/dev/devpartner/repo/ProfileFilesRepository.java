package dev.devpartner.repo;

import dev.devpartner.model.ProfileFiles;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.Optional;
import java.util.UUID;

/**
 * A repository for profile attachments.
 * <p>Responsibility — Load file contents only after the service has checked the viewer's permissions.
 */
public interface ProfileFilesRepository extends JpaRepository<ProfileFiles, UUID> {
    @Query("select file.cover from ProfileFiles file where file.profileId = :id")
    Optional<byte[]> findCover(UUID id);

    @Query("select file.resume from ProfileFiles file where file.profileId = :id")
    Optional<byte[]> findResume(UUID id);
}
