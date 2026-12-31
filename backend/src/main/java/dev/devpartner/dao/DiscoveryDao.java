package dev.devpartner.dao;

import dev.devpartner.model.Profile;
import dev.devpartner.service.CompatibilityService.Context;
import dev.devpartner.repo.ProfileRepository;
import jakarta.persistence.EntityManager;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * DAO stands for Data Access Object.
 * <p>Responsibility — Ask PostgreSQL for a bounded, eligible shortlist before the Java scoring pass.
 */
@Repository
public class DiscoveryDao {
    private final EntityManager database;
    private final String sql;
    private final ProfileRepository profiles;

    public DiscoveryDao(EntityManager database, ProfileRepository profiles) throws IOException {
        this.database = database;
        this.profiles = profiles;
        this.sql = new ClassPathResource("discovery-candidates.sql").getContentAsString(StandardCharsets.UTF_8);
    }

    public List<Profile> candidates(Profile owner, Context context, int limit) {
        return hydrate(keys(owner, context, limit, 0));
    }

    @SuppressWarnings("unchecked")
    public List<String> keys(Profile owner, Context context, int limit, int offset) {
        var plan = context.plan();
        return database.createNativeQuery(sql, String.class)
                .setParameter("account",owner.getAccountId()).setParameter("viewer",owner.getPublicId())
                .setParameter("hidden",plan.mode().equals("HIDDEN")).setParameter("saved",plan.mode().equals("SAVED"))
                .setParameter("must",String.join(",",plan.required())).setParameter("target",String.join(",",context.targets()))
                .setParameter("roleSearch",context.roleSearch())
                .setParameter("desired",String.join(",",context.desired()))
                .setParameter("complement",plan.mode().equals("COMPLEMENTARY") && plan.usesProfileSkills())
                .setParameter("goals",String.join(",",context.preferences()))
                .setParameter("partial",String.join(",",context.prefixes()))
                .setParameter("skillWeight",context.points().get("skills"))
                .setParameter("goalWeight",context.points().get("collaboration"))
                .setParameter("personalized",plan.usesProfileSkills())
                .setParameter("requireHit",plan.requiresSharedSkill())
                .setParameter("college",plan.college()).setParameter("branch",plan.branch())
                .setParameter("academicYear",plan.year()).setParameter("availability",plan.availability())
                .setParameter("goal",plan.collaboration()).setParameter("level",plan.level())
                .setParameter("keywords",plan.text()).setParameter("project",plan.project())
                .setFirstResult(offset).setMaxResults(limit).getResultList();
    }

    public List<Profile> hydrate(List<String> ids) {
        if (ids.isEmpty()) return List.of();
        var byId = new HashMap<String,Profile>();
        profiles.findAllById(ids).forEach(p -> byId.put(p.getAccountId(), p));
        return ids.stream().map(byId::get).filter(Objects::nonNull).toList();
    }
}
