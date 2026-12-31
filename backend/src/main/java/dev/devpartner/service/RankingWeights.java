package dev.devpartner.service;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.util.*;

/**
 * These settings are shared by every discovery mode.
 * <p>Responsibility — Check that the two point budgets add up to 100 before ranking profiles.
 */
@Component
public class RankingWeights {
    private final Map<String,Double> points;

    public RankingWeights(Environment environment) {
        var values = environment.getRequiredProperty("discovery.weights.default").split(",", -1);
        if (values.length != 2) throw new IllegalArgumentException("Expected skill and collaboration weights");
        double skills = Double.parseDouble(values[0]);
        double goals = Double.parseDouble(values[1]);
        if (skills < 0 || goals < 0 || skills + goals != 100) {
            throw new IllegalArgumentException("Discovery weights must be non-negative and total 100");
        }
        points = Map.of("skills",skills,"collaboration",goals);
    }

    public Map<String,Double> points() { return points; }
}
