package dev.devpartner.controller;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.dto.StudentUpdate;
import dev.devpartner.dto.VisitorProfile;
import dev.devpartner.security.OAuthIdentityMapper;
import dev.devpartner.service.ProfileMediaService;
import dev.devpartner.service.StudentService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.UUID;

/**
 * These routes connect the editor and visitor page to the student services.
 * <p>Responsibility — Always take the editor's identity from OAuth and pass the viewer to every protected read.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class StudentController {
    private final StudentService students;
    private final ProfileMediaService media;
    private final OAuthIdentityMapper identities;

    @PutMapping("/me/student")
    public ProfileResponse save(OAuth2AuthenticationToken login, @RequestBody StudentUpdate edit) {
        return students.update(identities.from(login), edit);
    }

    @GetMapping("/profiles/{id}")
    public VisitorProfile view(OAuth2AuthenticationToken login, @PathVariable UUID id) {
        return students.visit(identities.from(login).accountId(), id);
    }

    @PostMapping("/me/files/{kind}")
    public ProfileResponse upload(OAuth2AuthenticationToken login, @PathVariable String kind,
                                  @RequestParam Long revision, @RequestParam MultipartFile file) {
        return media.save(identities.from(login).accountId(), kind, revision, file);
    }

    @DeleteMapping("/me/files/{kind}")
    public ProfileResponse remove(OAuth2AuthenticationToken login, @PathVariable String kind, @RequestParam Long revision) {
        return media.save(identities.from(login).accountId(), kind, revision, null);
    }

    @GetMapping(value = "/profiles/{id}/cover", produces = MediaType.IMAGE_JPEG_VALUE)
    public byte[] cover(OAuth2AuthenticationToken login, @PathVariable UUID id) {
        return media.load(identities.from(login).accountId(), id, true);
    }

    @GetMapping("/profiles/{id}/resume")
    public ResponseEntity<byte[]> resume(OAuth2AuthenticationToken login, @PathVariable UUID id) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header("Content-Disposition", "attachment; filename=resume.pdf")
                .body(media.load(identities.from(login).accountId(), id, false));
    }
}
