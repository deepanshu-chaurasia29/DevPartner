package dev.devpartner.dto;

import java.util.UUID;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Carry the selected developer's public reference from the Connect button.
 */
public record SendConnectionRequest(UUID recipientKey, Introduction introduction) {}
