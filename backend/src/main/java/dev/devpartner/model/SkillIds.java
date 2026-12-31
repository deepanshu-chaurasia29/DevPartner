package dev.devpartner.model;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/**
 * This catalogue gives a skill one stable, lowercase text ID.
 * <p>Responsibility — Share aliases across profile indexing, requests and search without changing saved labels.
 */
public final class SkillIds {
    private static final Map<String,String> IDS = new LinkedHashMap<>();
    private static final Map<String,String> LABELS = new LinkedHashMap<>();
    private static final Pattern SPACES = Pattern.compile("(?U)\\s+");
    private static final Pattern NAME = Pattern.compile(
            "\\.?[\\p{L}\\p{Nd}]+(?:[._/-][\\p{L}\\p{Nd}]+)*(?:(?:\\+{1,2}|#)[0-9]*)?");
    static {
        try (var reader = new BufferedReader(new InputStreamReader(
                Objects.requireNonNull(SkillIds.class.getResourceAsStream("/skill-names.tsv")), StandardCharsets.UTF_8))) {
            var rows = reader.lines().map(line -> line.split("\\t")).toList();
            for (var row : rows) {
                String id = compact(row[0]);
                LABELS.put(id, row[0]);
                IDS.put(id, id);
            }
            for (var row : rows) for (String alias : row) IDS.putIfAbsent(compact(alias), compact(row[0]));
            IDS.put("ml", "machinelearning");
            IDS.put("backenddevelopment", "backend");
            IDS.put("frontenddevelopment", "frontend");
        } catch (java.io.IOException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    private SkillIds() {}

    public static String compact(String name) {
        return SPACES.matcher(name).replaceAll("").toLowerCase(Locale.ROOT);
    }
    public static String id(String name) {
        String value = compact(name);
        return IDS.getOrDefault(value, value);
    }
    public static String label(String id) { return LABELS.getOrDefault(id, id); }
    public static Set<String> terms() { return Collections.unmodifiableSet(IDS.keySet()); }
    public static boolean valid(String name) { return NAME.matcher(name).matches(); }

    public static Set<String> distinct(Collection<String> names) {
        var keys = new LinkedHashSet<String>();
        if (names == null) return keys;
        for (String name : names) {
            if (name == null) continue;
            String key = id(name);
            if (valid(key)) keys.add(key);
        }
        return keys;
    }

    public static List<String> sorted(Collection<String> names) {
        return distinct(names).stream().sorted().toList();
    }
}
