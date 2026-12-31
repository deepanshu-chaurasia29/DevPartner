package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Map;

/**
 * This section holds a student's optional profile information and contact preferences.
 * <p>Responsibility — Map the preferences row to the field names used by the profile editor.
 */
@Embeddable
record ProfilePreferences(
        @Column(table="profile_preferences", name="languages", length=120) String languages,
        @Column(table="profile_preferences", name="programming", length=300) String programming,
        @Column(table="profile_preferences", name="tools", length=300) String tools,
        @Column(table="profile_preferences", name="learning", length=300) String learning,
        @Column(table="profile_preferences", name="goals", length=300) String goals,
        @Column(table="profile_preferences", name="interests", length=300) String interests,
        @Column(table="profile_preferences", name="contact_email", length=120) String contactEmail,
        @Column(table="profile_preferences", name="needs", length=120) String needs,
        @Column(table="profile_preferences", name="availability", length=120) String availability,
        @Column(table="profile_preferences", name="measure_discovery", length=120) String measureDiscovery) {

    static ProfilePreferences from(Map<String,String> fields) {
        return new ProfilePreferences(
                fields.get("languages"), fields.get("programming"), fields.get("tools"),
                fields.get("learning"), fields.get("goals"), fields.get("interests"),
                fields.get("contactEmail"), fields.get("needs"), fields.get("availability"),
                fields.get("measureDiscovery"));
    }

    void addTo(Map<String,String> fields) {
        if (languages != null) fields.put("languages",languages);
        if (programming != null) fields.put("programming",programming);
        if (tools != null) fields.put("tools",tools);
        if (learning != null) fields.put("learning",learning);
        if (goals != null) fields.put("goals",goals);
        if (interests != null) fields.put("interests",interests);
        if (contactEmail != null) fields.put("contactEmail",contactEmail);
        if (needs != null) fields.put("needs",needs);
        if (availability != null) fields.put("availability",availability);
        if (measureDiscovery != null) fields.put("measureDiscovery",measureDiscovery);
    }
}
