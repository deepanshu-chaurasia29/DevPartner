package dev.devpartner.dto;

import java.util.List;
import java.util.Map;

/**
 * This DTO explains a recommendation.
 * <p>Responsibility — Send the weighted result together with the evidence used to calculate it.
 */
public record Compatibility(Double score, List<String> matching, List<String> complementary,
                            List<String> reasons, Map<String,Double> criteria,
                            Map<String,Double> weights, boolean wanted, boolean learning) {}
