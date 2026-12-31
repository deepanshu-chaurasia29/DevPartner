package dev.devpartner.model;

import jakarta.persistence.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;
import org.hibernate.annotations.SecondaryRow;
import org.springframework.data.domain.Persistable;

import java.time.Instant;
import java.util.*;

/**
 * An entity is a Java object that represents a database row.
 * <p>Responsibility — Keep each student's sections linked to the same account and supply their public profile key for discovery.
 */
@Entity
@Table(name = "profiles", indexes = @Index(name = "profiles_public_id_uidx", columnList = "public_id", unique = true))
@SecondaryTable(name="profile_education", pkJoinColumns=@PrimaryKeyJoinColumn(name="account_id"))
@SecondaryTable(name="profile_preferences", pkJoinColumns=@PrimaryKeyJoinColumn(name="account_id"))
@SecondaryRow(table="profile_education", optional=false)
@SecondaryRow(table="profile_preferences", optional=false)
public class Profile implements Persistable<String> {
    @Id
    @Column(name = "account_id", length = 300, updatable = false)
    private String accountId;

    @Column(name = "public_id", nullable = false, updatable = false)
    private UUID publicId;

    @Column(nullable = false, length = 16, updatable = false)
    private String provider;

    @Column(name = "display_name", nullable = false)
    private String displayName;

    @Column(name = "name_edited")
    private Boolean nameEdited;

    @Column(length = 80)
    private String headline;

    @Column(length = 80)
    private String location;

    @Column(length = 400)
    private String bio;

    @Column(name = "learning_goal", length = 160)
    private String learningGoal;

    @Column(name = "profile_revision")
    private Long profileRevision;

    // Null keeps the provider default. An empty value explicitly selects initials.
    @Column(name = "custom_avatar")
    private String customAvatar;

    private String username;

    @Column(length = 30, unique = true)
    private String handle;
    @Column(length = 320)
    private String email;
    @Column(length = 12)
    private String onboarding;

    @Embedded
    private ProfileEducation education;
    @Embedded
    private ProfilePreferences preferences;

    @ElementCollection
    @CollectionTable(name="profile_skill_levels", joinColumns=@JoinColumn(name="account_id"))
    @MapKeyColumn(name="skill_key", length=80)
    @Column(name="proficiency", length=16, nullable=false)
    private Map<String,String> levels = new LinkedHashMap<>();

    @ElementCollection
    @CollectionTable(name="profile_collaboration_goals", joinColumns=@JoinColumn(name="account_id"))
    @OrderColumn(name="position")
    @Fetch(FetchMode.SUBSELECT)
    @Column(name="goal", length=60, nullable=false)
    private List<String> openTo = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name="profile_links", joinColumns=@JoinColumn(name="account_id"))
    @OrderColumn(name="position")
    @Fetch(FetchMode.SUBSELECT)
    private List<StudentDetails.Link> links = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name="profile_projects", joinColumns=@JoinColumn(name="account_id"))
    @OrderColumn(name="position")
    @Fetch(FetchMode.SUBSELECT)
    private List<StudentDetails.Project> projects = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name="profile_experience", joinColumns=@JoinColumn(name="account_id"))
    @OrderColumn(name="position")
    @Fetch(FetchMode.SUBSELECT)
    private List<StudentDetails.Experience> experience = new ArrayList<>();

    @Embedded
    private Privacy privacy;
    @Column(name = "cover_path")
    private String cover;
    @Column(name = "has_resume")
    private Boolean resume;
    @Column(name = "last_seen")
    private Instant lastSeen;

    @Column(name = "avatar_url")
    private String avatarUrl;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name="profile_skills", joinColumns=@JoinColumn(name="account_id"))
    @OrderColumn(name="position")
    @Fetch(FetchMode.SUBSELECT)
    private List<ProfileSkill> skills = new ArrayList<>();
    private transient List<String> matchingSkills;
    @Column(name = "search_text", columnDefinition = "text")
    private String searchText;
    @Column(name = "account_status", length = 16)
    private String accountStatus = "ACTIVE";

    public boolean active() { return accountStatus == null || accountStatus.equals("ACTIVE"); }

    // Index only fields a member can discover. Never include email, grades or private activity.
    @PrePersist
    @PreUpdate
    public void indexForSearch() {
        matchingSkills = null;
        var text = new StringBuilder();
        for (String value : new String[]{displayName, getUsername(), headline, bio, learningGoal}) {
            if (value != null) text.append(value).append(' ');
        }
        for (String field : List.of("college","branch","interests","goals","learning","needs")) {
            text.append(discoveryField(field)).append(' ');
        }
        projects.forEach(project -> text.append(project.name()).append(' ')
                .append(project.description()).append(' ').append(project.technologies()).append(' '));
        searchText = text.append(String.join(" ", matchingSkills())).toString();
    }

    protected Profile() {
        // Required by JPA.
    }

    public Profile(AccountIdentity identity) {
        accountId = identity.accountId();
        publicId = UUID.randomUUID();
        provider = identity.provider();
        onboarding = "NEW";
        refreshIdentity(identity);
    }

    public void refreshIdentity(AccountIdentity identity) {
        if (!accountId.equals(identity.accountId())) {
            throw new IllegalArgumentException("Profile owner mismatch");
        }
        if (!provider.equals(identity.provider())) return;
        if (!Boolean.TRUE.equals(nameEdited)) displayName = identity.displayName();
        if (email == null && identity.email() != null && identity.email().length() <= 320) email = identity.email();
        username = identity.username();
        avatarUrl = identity.avatarUrl();
    }

    public void replaceSkills(List<String> values) {
        replace(skills,values.stream().map(ProfileSkill::from).toList());
        matchingSkills = null;
        searchText = null; // Rebuild on flush so a detached edit never loads the lazy portfolio.
    }

    // Reuse the current catalogue for migrated labels, including aliases such as JS.
    public void rebuildSearchIndex() {
        replaceSkills(getSkills());
        indexForSearch();
    }

    public List<String> matchingSkills() {
        if (matchingSkills == null) {
            matchingSkills = skills.stream().map(ProfileSkill::key).filter(Objects::nonNull)
                    .distinct().sorted().toList();
        }
        return matchingSkills;
    }

    public void editDetails(String name, String headline, String location, String bio, String learningGoal) {
        nameEdited = true;
        this.displayName = name;
        this.headline = headline;
        this.location = location;
        this.bio = bio;
        this.learningGoal = learningGoal;
        this.profileRevision = getRevision() + 1;
    }

    public void setUploadedPhoto(boolean uploaded) {
        customAvatar = uploaded ? "/api/photos/" + publicId + "?v=" + getRevision() : "";
    }

    // Assigned OAuth keys exist before the first save. Persist new profiles with their complete lists.
    @Override public boolean isNew() { return createdAt == null; }
    @Override public String getId() { return accountId; }

    public String getAccountId() { return accountId; }
    public UUID getPublicId() { return publicId; }
    public String getDisplayName() { return displayName; }
    public String getUsername() { return handle == null ? username : handle; }
    public String getEmail() { return email; }
    public String getOnboarding() { return onboarding; }
    public void finishOnboarding(boolean skip) { onboarding = skip ? "SKIPPED" : "COMPLETE"; }
    public void setHandle(String value) { handle = value; }
    public void setStudent(StudentDetails details) {
        education = ProfileEducation.from(details.fields());
        preferences = ProfilePreferences.from(details.fields());
        // Only edit visible levels. Saving a different section must not discard a hidden level.
        for (String key : matchingSkills()) {
            String level = details.fields().get("level." + key);
            if (level == null) levels.remove(key);
            else levels.put(key, level);
        }
        replace(openTo,details.openTo());
        replace(links,details.links());
        replace(projects,details.projects());
        replace(experience,details.experience());
        searchText = null;
    }

    private static <T> void replace(List<T> stored, List<T> values) {
        if (stored.equals(values)) return;
        stored.clear();
        stored.addAll(values);
    }

    // Discovery never needs to load a candidate's portfolio, links, grades or contact settings.
    public String discoveryField(String field) {
        String value = switch (field) {
            case "college" -> education == null ? null : education.college();
            case "branch" -> education == null ? null : education.branch();
            case "availability" -> preferences == null ? null : preferences.availability();
            case "needs" -> preferences == null ? null : preferences.needs();
            case "learning" -> preferences == null ? null : preferences.learning();
            case "interests" -> preferences == null ? null : preferences.interests();
            case "goals" -> preferences == null ? null : preferences.goals();
            default -> throw new IllegalArgumentException("Unknown discovery field");
        };
        return Objects.requireNonNullElse(value,"");
    }

    public boolean allowsDiscoveryMetrics() {
        return preferences != null && "yes".equals(preferences.measureDiscovery());
    }

    public List<String> getOpenTo() { return List.copyOf(openTo); }

    public StudentDetails getStudent() {
        var fields = new LinkedHashMap<String,String>();
        if (education != null) education.addTo(fields);
        if (preferences != null) preferences.addTo(fields);
        // Keep older level rows private when a skill is removed.
        for (String key : matchingSkills()) {
            String level = levels.get(key);
            if (level != null) fields.put("level." + key, level);
        }
        return new StudentDetails(fields,getOpenTo(),List.copyOf(links),List.copyOf(projects),List.copyOf(experience));
    }

    public Privacy getPrivacy() { return privacy == null ? Privacy.defaults() : privacy; }
    public void setPrivacy(Privacy settings) { privacy = settings; }
    public void touch() { profileRevision = getRevision() + 1; }
    public String getCover() { return cover; }
    public void setCover(boolean present) { cover = present ? "/api/profiles/" + publicId + "/cover?v=" + getRevision() : null; }
    public boolean hasResume() { return Boolean.TRUE.equals(resume); }
    public void setResume(boolean value) { resume = value; }
    public Instant getLastSeen() { return lastSeen; }
    public String getAvatarUrl() { return customAvatar == null ? avatarUrl : customAvatar; }
    public String getCustomAvatar() { return customAvatar; }
    public String getHeadline() { return headline; }
    public String getLocation() { return location; }
    public String getBio() { return bio; }
    public String getLearningGoal() { return learningGoal; }
    public long getRevision() { return profileRevision == null ? 0 : profileRevision; }
    public String getProvider() { return provider; }
    public List<String> getSkills() { return skills.stream().map(ProfileSkill::label).toList(); }
}
