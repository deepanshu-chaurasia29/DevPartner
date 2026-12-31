package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * This row represents one skill in the student's chosen order.
 * <p>Responsibility — Preserve the displayed label and provide its canonical key for discovery.
 */
@Embeddable
record ProfileSkill(@Column(nullable=false,length=40) String label,
                    @Column(name="skill_key",length=80) String key) {
    static ProfileSkill from(String label) {
        String key = SkillIds.id(label);
        return new ProfileSkill(label, SkillIds.valid(key) ? key : null);
    }
}
