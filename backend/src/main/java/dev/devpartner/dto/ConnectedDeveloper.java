package dev.devpartner.dto;

import java.util.UUID;

/**
 * This response represents a developer who has an accepted connection with the signed-in user.
 * <p>Responsibility — Give the dashboard the connected developer's name and public reference.
 */
public record ConnectedDeveloper(UUID developerKey, String username, String name, String avatar,
                                 String messages, String calls) {}
