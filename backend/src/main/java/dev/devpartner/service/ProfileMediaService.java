package dev.devpartner.service;

import lombok.RequiredArgsConstructor;
import dev.devpartner.dto.ProfileResponse;
import dev.devpartner.exception.InvalidProfileException;
import dev.devpartner.model.ProfileFiles;
import dev.devpartner.repo.ProfileFilesRepository;
import org.apache.pdfbox.Loader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

/**
 * A media service checks covers and résumés before storage.
 * <p>Responsibility — Keep one file of each kind per owner and enforce privacy even when a URL is copied.
 */
@Service
@RequiredArgsConstructor
public class ProfileMediaService {
    private final ProfileFilesRepository files;
    private final ProfilePhotoPolicy photos;
    private final StudentService students;
    private final ProfileAccess access;
    private final ProfileChanges changes;

    @Transactional
    public ProfileResponse save(String account, String kind, Long revision, MultipartFile input) {
        boolean cover = kind.equals("cover");
        if (!cover && !kind.equals("resume")) throw ProfileAccess.hidden();
        byte[] bytes = input == null ? null : validate(input, cover);
        var profile = students.locked(account, revision);
        var media = files.findById(profile.getPublicId()).orElseGet(() -> new ProfileFiles(profile.getPublicId()));
        profile.touch();
        if (cover) {
            media.setCover(bytes);
            profile.setCover(bytes != null);
        } else {
            media.setResume(bytes);
            profile.setResume(bytes != null);
        }
        files.save(media);
        changes.notifyFriends(profile.getAccountId());
        return ProfileResponse.from(profile);
    }

    private byte[] validate(MultipartFile input, boolean cover) {
        if (input.isEmpty() || input.getSize() > 5 * 1024 * 1024) throw new InvalidProfileException("Choose a file up to 5 MB.");
        try {
            byte[] bytes = input.getBytes();
            if (cover) return photos.decode(bytes, true);
            if ("application/pdf".equals(input.getContentType()) && bytes.length > 5
                    && new String(bytes,0,5,java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-")) {
                try (var document = Loader.loadPDF(bytes)) {
                    var catalog = document.getDocumentCatalog();
                    if (!document.isEncrypted() && document.getNumberOfPages() > 0 && document.getNumberOfPages() <= 30
                            && !(catalog.getOpenAction() instanceof org.apache.pdfbox.pdmodel.interactive.action.PDAction)
                            && (catalog.getNames() == null
                            || (catalog.getNames().getEmbeddedFiles() == null && catalog.getNames().getJavaScript() == null))) {
                        return bytes;
                    }
                }
            }
        } catch (IOException | IllegalArgumentException malformed) { /* Return a safe validation message. */ }
        throw new InvalidProfileException("Upload a readable PDF with 1–30 pages, without passwords or embedded files.");
    }

    @Transactional(readOnly = true)
    public byte[] load(String viewer, UUID id, boolean cover) {
        var view = access.check(viewer, id);
        if (!cover && !view.allows(view.profile().getPrivacy().resume())) throw ProfileAccess.hidden();
        return (cover ? files.findCover(id) : files.findResume(id)).orElseThrow(ProfileAccess::hidden);
    }
}
