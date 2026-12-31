package dev.devpartner.repo;

import dev.devpartner.model.DiscoveryFeedback;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.*;

/**
 * A repository for private choices.
 * <p>Responsibility — Read the viewer's feedback and check blocks in both directions.
 */
public interface DiscoveryFeedbackRepository extends JpaRepository<DiscoveryFeedback,String> {
    Optional<DiscoveryFeedback> findByViewerAndSubject(UUID viewer, UUID subject);
    List<DiscoveryFeedback> findByViewerAndSubjectIn(UUID viewer, Collection<UUID> subjects);

    @Query("""
            select p.publicId from Profile p where p.publicId in :keys and p.publicId<>:viewer
              and coalesce(p.accountStatus,'ACTIVE')='ACTIVE'
              and coalesce(p.privacy.visibility,'members')='members'
              and not exists (select 1 from DiscoveryFeedback f where f.blocked=true and
                ((f.viewer=:viewer and f.subject=p.publicId) or (f.viewer=p.publicId and f.subject=:viewer)))
            """)
    List<UUID> visibleForMeasurement(UUID viewer, Collection<UUID> keys);

    @Query("""
            select count(f)>0 from DiscoveryFeedback f where f.blocked=true and
            ((f.viewer=:a and f.subject=:b) or (f.viewer=:b and f.subject=:a))
            """)
    boolean blocked(UUID a, UUID b);
}
