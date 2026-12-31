package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * An entity represents one database row.
 * <p>Responsibility — Keep a developer's processed photo separate from the details loaded in searches.
 */
@Entity
@Table(name = "profile_photos")
public class ProfilePhoto {
    @Id
    @Column(name = "profile_id")
    private UUID profileId;

    @Column(nullable = false)
    private byte[] jpeg;

    protected ProfilePhoto() {}

    public ProfilePhoto(UUID profileId, byte[] jpeg) {
        this.profileId = profileId;
        this.jpeg = jpeg;
    }

    public byte[] getJpeg() { return jpeg; }
}
