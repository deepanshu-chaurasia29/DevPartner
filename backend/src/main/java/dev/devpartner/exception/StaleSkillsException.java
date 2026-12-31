package dev.devpartner.exception;

import dev.devpartner.dto.ProfileResponse;

/**
 * This exception means another editor saved a different list of skills first.
 * <p>Responsibility — Stop the write and give the signed-in user the latest profile to review.
 */
public class StaleSkillsException extends RuntimeException {
    private final ProfileResponse current;

    public StaleSkillsException(ProfileResponse current) {
        super("Your skills changed in another tab or device. Review them before saving.");
        this.current = current;
    }

    public ProfileResponse current() {
        return current;
    }
}
