package com.railway.concessionsystem.service;

import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Set;

/**
 * PHASE 2 PART 4 - FILE UPLOAD SECURITY.
 *
 * Previously only the Aadhaar upload had any validation at all (extension
 * only), and even that only checked the filename suffix - not the declared
 * MIME type or the actual file bytes. Caste certificate, "other document",
 * and previous-pass uploads had ZERO validation - any file of any type or
 * size could be uploaded and served back from /uploads/**.
 *
 * This class is now the single gate all four upload fields in
 * ApplicationService go through. It checks, in order:
 *  1. Extension is in the allow-list (.jpg/.jpeg/.png/.pdf).
 *  2. Declared Content-Type is in the allow-list.
 *  3. The first bytes of the file match the expected format's magic number
 *     (defeats "rename shell.php to shell.jpg" - extension/MIME type are
 *     both attacker-controlled, the actual bytes are not).
 *  4. Size is within the configured maximum.
 *
 * Filenames are never derived from the client-supplied original filename
 * (ApplicationService.saveFile builds `studentId_type_<uuid>.ext`), which
 * already prevents directory-traversal via filename and was true before
 * this phase too - this class only adds the content/type/size checks.
 */
@Component
public class FileValidationUtil {

    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".jpg", ".jpeg", ".png", ".pdf");

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/png", "application/pdf");

    private static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024; // 5MB per document

    public void validate(MultipartFile file, String fieldLabel) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(fieldLabel + " is empty");
        }

        if (file.getSize() > MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(fieldLabel + " exceeds the 5MB size limit");
        }

        String originalName = file.getOriginalFilename();
        String extension = extractExtension(originalName);

        if (!ALLOWED_EXTENSIONS.contains(extension)) {
            throw new IllegalArgumentException(
                    fieldLabel + ": only JPG, JPEG, PNG, or PDF files are allowed");
        }

        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new IllegalArgumentException(
                    fieldLabel + ": file type could not be verified as JPG, PNG, or PDF");
        }

        try {
            byte[] header = readHeader(file, 8);
            if (!matchesMagicNumber(header, contentType)) {
                throw new IllegalArgumentException(
                        fieldLabel + ": file content does not match its declared type");
            }
        } catch (IOException e) {
            throw new IllegalArgumentException(fieldLabel + ": unable to read uploaded file");
        }
    }

    private String extractExtension(String filename) {
        if (filename == null) {
            return "";
        }
        // Guard against path traversal / null-byte tricks in the original
        // filename even though it's never used to build the stored path.
        String sanitized = filename.replace("\0", "");
        int lastSlash = Math.max(sanitized.lastIndexOf('/'), sanitized.lastIndexOf('\\'));
        String baseName = lastSlash >= 0 ? sanitized.substring(lastSlash + 1) : sanitized;
        int dot = baseName.lastIndexOf('.');
        if (dot < 0) {
            return "";
        }
        return baseName.substring(dot).toLowerCase();
    }

    private byte[] readHeader(MultipartFile file, int bytes) throws IOException {
        byte[] buffer = new byte[bytes];
        try (var in = file.getInputStream()) {
            int read = in.read(buffer);
            if (read < bytes) {
                byte[] shrunk = new byte[Math.max(read, 0)];
                System.arraycopy(buffer, 0, shrunk, 0, shrunk.length);
                return shrunk;
            }
        }
        return buffer;
    }

    private boolean matchesMagicNumber(byte[] header, String contentType) {
        if (header.length < 3) {
            return false;
        }

        switch (contentType.toLowerCase()) {
            case "image/jpeg":
                return (header[0] & 0xFF) == 0xFF && (header[1] & 0xFF) == 0xD8;
            case "image/png":
                return header.length >= 4
                        && (header[0] & 0xFF) == 0x89
                        && header[1] == 0x50 && header[2] == 0x4E && header[3] == 0x47;
            case "application/pdf":
                return header.length >= 4
                        && header[0] == 0x25 && header[1] == 0x50 && header[2] == 0x44 && header[3] == 0x46; // "%PDF"
            default:
                return false;
        }
    }
}
