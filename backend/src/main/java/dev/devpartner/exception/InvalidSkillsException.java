package dev.devpartner.exception;

/**
 * SkillPolicy raises this error when a submitted list breaks a skill rule.
 * <p>Responsibility — Carry the reason for rejecting the edit to ApiExceptionHandler.
 */
public class InvalidSkillsException extends RuntimeException {
    public InvalidSkillsException(String message) {
        super(message);
    }
}
