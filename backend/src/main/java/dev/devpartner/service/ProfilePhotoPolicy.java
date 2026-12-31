package dev.devpartner.service;

import dev.devpartner.exception.InvalidProfileException;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;

/**
 * A photo policy checks images before they reach storage.
 * <p>Responsibility — Check the browser's square JPEG, then write only the decoded pixels to a fresh
 * image so the original file and camera metadata stay out of the database.
 */
@Component
public class ProfilePhotoPolicy {
    private static final String PREFIX = "data:image/jpeg;base64,";
    private static final int MAX_BYTES = 256 * 1024;

    public byte[] process(String source) {
        if (!source.startsWith(PREFIX) || source.length() > PREFIX.length() + 4 * ((MAX_BYTES + 2) / 3)) {
            throw invalid();
        }
        try {
            return decode(Base64.getDecoder().decode(source.substring(PREFIX.length())), false);
        } catch (IllegalArgumentException error) {
            throw invalid();
        }
    }

    public byte[] decode(byte[] bytes, boolean cover) {
        var reader = ImageIO.getImageReadersByFormatName("JPEG").next();
        try {
            if (bytes.length > (cover ? 4 * MAX_BYTES : MAX_BYTES)) throw invalid();
            try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
                reader.setInput(stream, true, true);
                int size = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (cover ? size != 1200 || height != 320 : size != height || size < 64 || size > 512) throw invalid();
                var image = reader.read(0);
                var output = new ByteArrayOutputStream();
                try (var encoded = new MemoryCacheImageOutputStream(output)) {
                    if (!ImageIO.write(image, "jpeg", encoded)) throw invalid();
                }
                return output.toByteArray();
            }
        } catch (IOException | IllegalArgumentException error) {
            throw invalid();
        } finally {
            reader.dispose();
        }
    }

    private InvalidProfileException invalid() {
        return new InvalidProfileException("Could not read this photo. Select another JPG, PNG or WebP image.");
    }
}
