package dev.devpartner.service;

import dev.devpartner.exception.InvalidSkillsException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * SkillPolicy defines which skill names a user can save, including names like C++ and Node.js.
 * <p>Responsibility — Reject invalid tags and remove duplicates before ProfileService asks
 * ProfileDao to save the list.
 */
@Component
public class SkillPolicy {
    // Allow .NET, joined names like Node.js or CI/CD, and endings like C++, C# or C++17.
    private static final Pattern SKILL_NAME = Pattern.compile(
            "\\.?[\\p{L}\\p{Nd}]+(?:[._/-][\\p{L}\\p{Nd}]+)*(?:(?:\\+{1,2}|#)[0-9]*)?");
    private static final int MAX_COUNT = 30;
    private static final int MAX_LENGTH = 40;

    public List<String> normalize(List<String> input) {
        if (input == null || input.isEmpty() || input.size() > MAX_COUNT) {
            throw new InvalidSkillsException("Choose 1 to 30 skills.");
        }
        var distinct = new LinkedHashMap<String, String>();
        for (String raw : input) {
            String skill = raw == null ? "" : raw.strip();
            if (skill.length() > MAX_LENGTH) {
                throw new InvalidSkillsException("Use up to 40 characters per skill.");
            }
            if (!SKILL_NAME.matcher(skill).matches()) {
                throw new InvalidSkillsException(
                        "Use a skill name like Java, C++ or Node.js. Leave out spaces, brackets and braces.");
            }
            distinct.putIfAbsent(skill.toLowerCase(Locale.ROOT), skill);
        }
        return List.copyOf(distinct.values());
    }
}
