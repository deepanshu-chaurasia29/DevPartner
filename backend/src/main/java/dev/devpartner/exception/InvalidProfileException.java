package dev.devpartner.exception;

/**
 * A validation error explains why a profile edit was refused.
 * <p>Responsibility — Give the editor a safe hint while leaving the existing profile alone.
 */
public class InvalidProfileException extends RuntimeException {
    public InvalidProfileException(String message) { super(message); }
}
