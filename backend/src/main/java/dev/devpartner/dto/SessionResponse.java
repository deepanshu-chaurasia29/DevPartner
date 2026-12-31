package dev.devpartner.dto;

import java.util.Map;

/**
 * <p>Responsibility — Tell the frontend which login options are available. After login, include the
 * user's profile and the security token needed to save changes.
 */
public record SessionResponse(Map<String, Boolean> providers, ProfileResponse user, String csrfToken,
                              java.util.List<String> accounts, String activeProvider) {}
