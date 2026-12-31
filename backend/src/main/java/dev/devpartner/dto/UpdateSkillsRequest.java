package dev.devpartner.dto;

import java.util.List;

/**
 * DTO stands for Data Transfer Object.
 * <p>Responsibility — Send the edited skills and the list the editor started with to ProfileController.
 */
public record UpdateSkillsRequest(List<String> skills, List<String> originalSkills) {}
