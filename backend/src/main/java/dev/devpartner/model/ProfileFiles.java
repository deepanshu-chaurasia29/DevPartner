package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * A profile's private files are kept out of the directory query.
 * <p>Responsibility — Store cover images and PDF résumés separately from public profile data.
 */
@Entity
@Table(name = "profile_files")
public class ProfileFiles {
    @Id @Column(name = "profile_id") private UUID profileId;
    private byte[] cover;
    private byte[] resume;

    protected ProfileFiles() {}
    public ProfileFiles(UUID id) { this.profileId = id; }
    public void setCover(byte[] content) { cover = content; }
    public void setResume(byte[] content) { resume = content; }
}
