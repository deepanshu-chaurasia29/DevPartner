package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dao.ProfileDao;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.dto.UpdateProfileRequest;
import dev.devpartner.exception.InvalidProfileException;
import dev.devpartner.model.AccountIdentity;
import dev.devpartner.model.Profile;
import dev.devpartner.model.ProfilePhoto;
import dev.devpartner.repo.ProfilePhotoRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * A service coordinates a complete profile edit.
 * <p>Responsibility — Check the signed-in user's details and save their profile and photo together.
 * Reject an older tab's changes if the profile has already been edited.
 */
@Service
@RequiredArgsConstructor
public class ProfileEditorService {
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{M}\\p{Nd} .’'_-]+");
    private static final Pattern UNSAFE = Pattern.compile("[\\p{Cc}\\p{Cs}<>\\x{202a}-\\x{202e}\\x{2066}-\\x{2069}]");
    private final ProfileDao profiles;
    private final ProfilePhotoRepository photos;
    private final ProfilePhotoPolicy policy;
    private final ProfileAccess access;
    private final ProfileChanges changes;

    @Transactional
    public ProfileResponse update(AccountIdentity owner, UpdateProfileRequest input) {
        return updateLocked(profiles.saveIdentity(owner), input);
    }

    // The student editor already holds the profile lock for its username and contact changes.
    ProfileResponse updateLocked(Profile profile, UpdateProfileRequest input) {
        if (!profile.active()) throw ProfileAccess.hidden();
        var name = text(input.name(), "Display name", 60);
        if (!NAME.matcher(name).matches() || name.codePoints().noneMatch(Character::isLetter)) {
            throw new InvalidProfileException("Use a name with at least one letter. Spaces, digits, dots, apostrophes, underscores and hyphens are fine.");
        }
        var headline = text(input.headline(), "Headline", 80);
        var location = text(input.location(), "Location", 80);
        var bio = text(input.bio(), "About me", 400);
        var goal = text(input.learningGoal(), "Learning goal", 160);
        if (input.revision() == null || input.revision() < 0) {
            throw new InvalidProfileException("Reload your profile before editing.");
        }
        var jpeg = input.photo() == null || input.photo().isEmpty() ? null : policy.process(input.photo());
        if (input.revision() != profile.getRevision()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
        profile.editDetails(name, headline, location, bio, goal);
        if (input.photo() != null) {
            if (jpeg == null) photos.deleteById(profile.getPublicId());
            else photos.save(new ProfilePhoto(profile.getPublicId(), jpeg));
            profile.setUploadedPhoto(jpeg != null);
        }
        changes.notifyFriends(profile.getAccountId());
        return ProfileResponse.from(profile);
    }

    @Transactional(readOnly = true)
    public byte[] photo(UUID publicId, String viewer) {
        access.check(viewer, publicId);
        return photos.findById(publicId).map(ProfilePhoto::getJpeg)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private String text(String raw, String label, int limit) {
        String value = raw == null ? "" : raw.strip();
        if (value.length() > limit) throw new InvalidProfileException(label + " can have up to " + limit + " characters.");
        if (value.isEmpty()) return value;
        String line = label.equals("About me") ? value.replace("\n", " ") : value;
        if (UNSAFE.matcher(line).find() || line.codePoints().noneMatch(Character::isLetterOrDigit)) {
            throw new InvalidProfileException(label + " needs letters or digits. Leave out angle brackets and control characters.");
        }
        return value;
    }
}
