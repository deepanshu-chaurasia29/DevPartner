package dev.devpartner.dto;

import java.util.List;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Carry the list of skills from the editor to ProfileController when the user
 * clicks Save.
 */
public record UpdateSkillsRequest(List<String> skills) {}
