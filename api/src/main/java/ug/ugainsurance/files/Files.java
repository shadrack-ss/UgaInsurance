package ug.ugainsurance.files;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.files.domain.StoredFile;
import ug.ugainsurance.files.infrastructure.StoredFileRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * Stores uploads and hands out download links (SDD 3.1.1, 5.2.3 iv). Only JPEG, PNG and PDF are
 * accepted, recognised by their first bytes rather than the name the phone sends. Each file gets
 * a SHA-256 hash and a scan. A file is only ever downloaded through a signed link that expires
 * after 15 minutes; which module may ask for a link is that module's decision.
 */
@Service
public class Files {

    /**
     * A phone photo at normal quality is 1 to 4 MB, a scanned PDF a little more. 10 MB leaves room for both and
     * stops one upload filling the disk.
     */
    public static final long MAX_BYTES = 10L * 1024 * 1024;
    /**
     * A file is never public. A link works for 15 minutes (SDD 5.2.3 iv), so one pasted into a chat stops
     * working before it can be passed around.
     */
    public static final Duration LINK_LIFETIME = Duration.ofMinutes(15);

    public record FileInfo(UUID id, String contentType, long sizeBytes, String sha256, String scanStatus,
                           UUID uploadedByClientId, UUID uploadedByStaffId, OffsetDateTime createdAt) {
    }

    public record Link(String url, Instant expiresAt) {
    }

    public record Content(String contentType, byte[] bytes) {
    }

    private final StoredFileRepository files;
    private final FileStore store;
    private final VirusScanner scanner;
    private final byte[] linkSecret;

    Files(StoredFileRepository files, FileStore store, VirusScanner scanner,
          @Value("${ugainsurance.security.file-link-secret:}") String linkSecret) {
        if (linkSecret == null || linkSecret.length() < 32) {
            throw new IllegalStateException("Set ugainsurance.security.file-link-secret (FILE_LINK_SECRET) to at least 32 characters");
        }
        this.files = files;
        this.store = store;
        this.scanner = scanner;
        this.linkSecret = linkSecret.getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public FileInfo store(Actor uploader, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw ApiException.badRequest("empty_file", "The file is empty", "file");
        }
        if (bytes.length > MAX_BYTES) {
            throw new ApiException(HttpStatus.CONTENT_TOO_LARGE, "file_too_large", "Files can be at most 10 MB");
        }
        String type = sniff(bytes);
        if (type == null) {
            throw ApiException.unprocessable("unsupported_file", "Send a photo (JPEG or PNG) or a PDF", "file");
        }
        String scan = scanner.scan(bytes);
        if ("infected".equals(scan)) {
            throw ApiException.unprocessable("file_infected", "This file looks unsafe and was not saved", "file");
        }
        UUID insurer = InsurerContext.require();
        UUID id = UUID.randomUUID();
        String key = insurer + "/" + OffsetDateTime.now().getYear() + "/" + id;
        try {
            store.put(key, bytes);
        } catch (IOException e) {
            throw new IllegalStateException("Could not store the file", e);
        }
        StoredFile f = new StoredFile();
        f.setInsurerId(insurer);
        f.setStorageKey(key);
        f.setContentType(type);
        f.setSizeBytes((long) bytes.length);
        f.setSha256(sha256(bytes));
        f.setScanStatus(scan);
        if ("client".equals(uploader.type())) {
            f.setUploadedByClientId(uploader.id());
        } else if ("staff".equals(uploader.type())) {
            f.setUploadedByStaffId(uploader.id());
        }
        return info(files.save(f));
    }

    @Transactional(readOnly = true)
    public Optional<FileInfo> find(UUID id) {
        return files.findByIdAndInsurerId(id, InsurerContext.require()).map(Files::info);
    }

    /** A link valid for 15 minutes. The caller has already decided this person may see the file. */
    public Link link(UUID id) {
        long expires = Instant.now().plus(LINK_LIFETIME).getEpochSecond();
        UUID insurer = InsurerContext.require();
        return new Link("/v1/files/" + id + "/content?expires=" + expires + "&sig=" + sign(id, insurer, expires),
                Instant.ofEpochSecond(expires));
    }

    /** The bytes behind a signed link; the link itself carries the insurer. */
    @Transactional(readOnly = true)
    public Content open(UUID id, long expires, String sig) {
        StoredFile f = files.findById(id).orElseThrow(Files::badLink);
        if (sig == null || !MessageDigest.isEqual(sig.getBytes(StandardCharsets.UTF_8),
                sign(id, f.getInsurerId(), expires).getBytes(StandardCharsets.UTF_8))) {
            throw badLink();
        }
        if (Instant.now().getEpochSecond() > expires) {
            throw new ApiException(HttpStatus.GONE, "link_expired", "This link has expired. Open the file again from the app");
        }
        if (!"clean".equals(f.getScanStatus())) {
            throw new ApiException(HttpStatus.CONFLICT, "file_not_clean", "This file has not passed its scan");
        }
        try {
            return new Content(f.getContentType(), store.get(f.getStorageKey()));
        } catch (IOException e) {
            throw new IllegalStateException("Could not read the file", e);
        }
    }

    static String sniff(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xff) == 0xFF && (b[1] & 0xff) == 0xD8 && (b[2] & 0xff) == 0xFF) {
            return "image/jpeg";
        }
        if (b.length >= 8 && (b[0] & 0xff) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') {
            return "image/png";
        }
        if (b.length >= 5 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F' && b[4] == '-') {
            return "application/pdf";
        }
        return null;
    }

    private String sign(UUID id, UUID insurer, long expires) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(linkSecret, "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal((id + ":" + insurer + ":" + expires).getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException badLink() {
        return new ApiException(HttpStatus.FORBIDDEN, "bad_link", "This link is not valid");
    }

    private static FileInfo info(StoredFile f) {
        return new FileInfo(f.getId(), f.getContentType(), f.getSizeBytes(), f.getSha256(), f.getScanStatus(),
                f.getUploadedByClientId(), f.getUploadedByStaffId(), f.getCreatedAt());
    }
}
