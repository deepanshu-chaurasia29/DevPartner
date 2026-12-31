package dev.devpartner.dto;

/**
 * This request describes one Discover search.
 * <p>Responsibility — Carry preferences and filters without accepting a viewer identity from the browser.
 */
public record DiscoveryQuery(String mode, String keywords, String required, String optional, String project,
                             String college, String branch, String year, String collaboration, String availability,
                             String level, Integer minimum, Integer page) {}
