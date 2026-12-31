package dev.devpartner.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.util.Map;

/**
 * This section holds a student's academic details.
 * <p>Responsibility — Map the education row to the field names used by the profile editor.
 */
@Embeddable
record ProfileEducation(
        @Column(table="profile_education", name="college", length=120) String college,
        @Column(table="profile_education", name="university", length=120) String university,
        @Column(table="profile_education", name="degree", length=120) String degree,
        @Column(table="profile_education", name="branch", length=120) String branch,
        @Column(table="profile_education", name="admission_year", length=120) String admission,
        @Column(table="profile_education", name="graduation_year", length=120) String graduation,
        @Column(table="profile_education", name="study_year", length=120) String year,
        @Column(table="profile_education", name="semester", length=120) String semester,
        @Column(table="profile_education", name="cgpa", length=120) String cgpa) {

    static ProfileEducation from(Map<String,String> fields) {
        return new ProfileEducation(
                fields.get("college"), fields.get("university"), fields.get("degree"),
                fields.get("branch"), fields.get("admission"), fields.get("graduation"),
                fields.get("year"), fields.get("semester"), fields.get("cgpa"));
    }

    void addTo(Map<String,String> fields) {
        if (college != null) fields.put("college",college);
        if (university != null) fields.put("university",university);
        if (degree != null) fields.put("degree",degree);
        if (branch != null) fields.put("branch",branch);
        if (admission != null) fields.put("admission",admission);
        if (graduation != null) fields.put("graduation",graduation);
        if (year != null) fields.put("year",year);
        if (semester != null) fields.put("semester",semester);
        if (cgpa != null) fields.put("cgpa",cgpa);
    }
}
