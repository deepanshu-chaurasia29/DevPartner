package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.List;
import java.util.Map;

/**
 * These details are edited a section at a time.
 * <p>Responsibility — Group the student's academic fields, badges and repeatable entries without duplicating skills.
 */
public record StudentDetails(Map<String, String> fields, List<String> openTo, List<Link> links,
                             List<Project> projects, List<Experience> experience) {
    public static StudentDetails empty() {
        return new StudentDetails(Map.of(), List.of(), List.of(), List.of(), List.of());
    }

    /** A profile link. Responsibility — Keep the site, optional label and destination together. */
    @Embeddable
    public record Link(@Column(length=30, nullable=false) String platform, @Column(length=50) String label,
                       @Column(columnDefinition="text") String url) {}

    /** A project. Responsibility — Describe the work, its links, current status and the student's contribution. */
    @Embeddable
    public record Project(@Column(length=100, nullable=false) String name, @Column(length=700) String description,
                          @Column(length=250) String technologies, @Column(columnDefinition="text") String repository,
                          @Column(columnDefinition="text") String demo, @Column(length=25) String status,
                          @Column(length=400) String contribution) {}

    /** A milestone. Responsibility — Describe one job, role, publication, certificate or achievement. */
    @Embeddable
    public record Experience(@Column(name="entry_type", length=50, nullable=false) String type,
                             @Column(length=120) String title, @Column(length=120) String organization,
                             @Column(name="entry_date", length=60) String date, @Column(length=600) String description,
                             @Column(columnDefinition="text") String url) {}
}
