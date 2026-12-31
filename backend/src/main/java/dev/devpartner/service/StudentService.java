package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.dto.StudentUpdate;
import dev.devpartner.dto.VisitorProfile;
import dev.devpartner.exception.InvalidProfileException;
import dev.devpartner.model.*;
import dev.devpartner.model.ConnectionRequest.Status;
import dev.devpartner.repo.ConnectionRequestRepository;
import dev.devpartner.repo.ProfileRepository;
import org.springframework.http.HttpStatus;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.UUID;

/**
 * This service coordinates onboarding, later edits and visitor views.
 * <p>Responsibility — Save only the signed-in student's revision and filter private data before it leaves the server.
 */
@Service
@RequiredArgsConstructor
public class StudentService {
    private final ProfileRepository profiles;
    private final ConnectionRequestRepository requests;
    private final ProfileEditorService editor;
    private final SkillPolicy skills;
    private final StudentPolicy policy;
    private final ProfileAccess access;
    private final SimpUserRegistry users;
    private final ProfileChanges changes;

    @Transactional
    public ProfileResponse update(AccountIdentity owner, StudentUpdate edit) {
        var profile = locked(owner.accountId(), edit.revision());
        String section = edit.section() == null ? "" : edit.section();
        switch (section) {
            case "onboarding", "skip" -> {
                if (!"NEW".equals(profile.getOnboarding())) throw conflict();
                boolean skip = section.equals("skip");
                if (!skip) {
                    rename(profile, edit.username());
                    if (edit.skills() != null && !edit.skills().isEmpty()) profile.replaceSkills(skills.normalize(edit.skills()));
                    profile.setStudent(policy.validate(edit.student()));
                }
                profile.finishOnboarding(skip);
            }
            case "personal" -> {
                if (edit.personal() == null) throw new InvalidProfileException("Enter your name.");
                rename(profile, edit.username());
                profile.setStudent(policy.validate(edit.student()));
                return editor.updateLocked(profile, edit.personal());
            }
            case "privacy" -> profile.setPrivacy(policy.privacy(edit.privacy()));
            case "details" -> profile.setStudent(policy.validate(edit.student()));
            default -> throw new InvalidProfileException("Choose a profile section.");
        }
        profile.touch();
        changes.notifyFriends(profile.getAccountId());
        return ProfileResponse.from(profile);
    }

    private void rename(Profile profile, String input) {
        String handle = policy.handle(input);
        if (profiles.existsByHandleAndAccountIdNot(handle, profile.getAccountId())) {
            throw new InvalidProfileException("That username is taken. Choose another.");
        }
        profile.setHandle(handle);
    }

    Profile locked(String owner, Long revision) {
        var profile = profiles.findByAccountId(owner).filter(Profile::active).orElseThrow(ProfileAccess::hidden);
        if (revision == null || profile.getRevision() != revision) throw conflict();
        return profile;
    }

    private static ResponseStatusException conflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "Your profile changed. Reload before saving.");
    }

    @Transactional(readOnly = true)
    public VisitorProfile visit(String viewer, UUID id) {
        var view = access.check(viewer, id);
        var profile = view.profile();
        List<String> ownSkills = view.owner() ? List.of()
                : profiles.findById(viewer).orElseThrow(ProfileAccess::hidden).matchingSkills();
        var match = skills.compareSorted(ownSkills, profile.matchingSkills());
        var privacy = profile.getPrivacy();
        var student = profile.getStudent();
        var fields = new HashMap<>(student.fields());
        String contact = fields.remove("contactEmail");
        fields.remove("measureDiscovery");
        if (!view.allows(privacy.cgpa())) fields.remove("cgpa");
        student = new StudentDetails(fields, student.openTo(), student.links(), student.projects(), student.experience());
        if (contact == null) contact = profile.getEmail();
        boolean online = users.getUser(profile.getAccountId()) != null;
        return new VisitorProfile(id, profile.getDisplayName(), profile.getUsername(), profile.getCustomAvatar(),
                profile.getCover(), profile.getHeadline(), profile.getLocation(), profile.getBio(), profile.getLearningGoal(),
                profile.getSkills(), student, view.allows(privacy.contact()) ? contact : null,
                profile.hasResume() && view.allows(privacy.resume()), view.allows(privacy.online()) ? online : null,
                view.allows(privacy.lastSeen()) && !online ? profile.getLastSeen() : null,
                relationship(viewer, view, match.canInvite()),
                view.connected() && privacy.allowsMessages(), view.connected() && privacy.allowsCalls(),
                match.shared(), match.searched(), match.percentage(), match.confidence(), view.owner() || view.connected() || match.canInvite() ? null :
                IntroductionPolicy.suggest(profiles.findById(viewer).orElseThrow(ProfileAccess::hidden), profile, null));
    }

    private String relationship(String viewer, ProfileAccess.View view, boolean qualifies) {
        if (view.owner()) return "owner";
        if (view.connected()) return "connected";
        var other = view.profile();
        var incoming = requests.findBySender_AccountIdAndRecipient_AccountId(other.getAccountId(), viewer);
        if (incoming.filter(r -> r.getStatus() == Status.PENDING).isPresent()) return "incoming";
        var sent = requests.findBySender_AccountIdAndRecipient_AccountId(viewer, other.getAccountId());
        if (sent.filter(r -> r.getStatus() == Status.PENDING).isPresent()) return "sent";
        if (sent.filter(r -> r.getStatus() == Status.REJECTED).isPresent()) return "closed";
        return qualifies ? "available" : "unmatched";
    }
}
