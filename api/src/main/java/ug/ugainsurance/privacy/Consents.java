package ug.ugainsurance.privacy;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.configuration.InsurerDirectory;
import ug.ugainsurance.privacy.domain.Consent;
import ug.ugainsurance.privacy.infrastructure.ConsentRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Consents with the privacy notice version they were given under (SRS FR-A-04, FR-A-09).
 * "service" is the use needed to run the cover and is always granted when the client agrees;
 * health, reading analytics and marketing are separate choices, the last two off by default.
 * Each answer is a new row, so the history is kept.
 */
@Service
public class Consents {

    /**
     * What the client chose. {@code agreed} is the "I have read the privacy summary" tick.
     * A choice left out counts as no (analytics and marketing are off by default, FR-A-04).
     */
    public record Choices(String noticeVersion, Boolean agreed, Boolean health, Boolean analytics, Boolean marketing) {

        boolean yes(Boolean value) {
            return Boolean.TRUE.equals(value);
        }
    }

    /** The current notice and where the client stands with it. */
    public record Status(String noticeVersion, String agreedVersion, boolean needsReconsent, String changes,
                         boolean health, boolean analytics, boolean marketing) {
    }

    /** The insurer's current privacy notice: its version and, after a change, what changed in plain words. */
    public record Notice(String version, String changes) {
    }

    private final ConsentRepository consents;
    private final InsurerDirectory insurers;

    public Consents(ConsentRepository consents, InsurerDirectory insurers) {
        this.consents = consents;
        this.insurers = insurers;
    }

    public Notice currentNotice() {
        InsurerDirectory.InsurerInfo insurer = insurers.findById(InsurerContext.require()).orElseThrow();
        return new Notice(insurer.privacyNoticeVersion(), insurer.privacyNoticeChanges());
    }

    /** Records all four answers at once, at sign-up or when agreeing to a changed notice. */
    @Transactional
    public Status record(UUID clientId, Choices choices) {
        Notice notice = currentNotice();
        if (!choices.yes(choices.agreed())) {
            throw ApiException.unprocessable("consent_required",
                    "Tick that you have read the privacy summary to continue", "agreed");
        }
        if (!notice.version().equals(choices.noticeVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "notice_changed",
                    "The privacy notice has changed. Read the new summary first.", "noticeVersion");
        }
        OffsetDateTime now = OffsetDateTime.now();
        save(clientId, "service", true, notice.version(), now);
        save(clientId, "health", choices.yes(choices.health()), notice.version(), now);
        save(clientId, "analytics", choices.yes(choices.analytics()), notice.version(), now);
        save(clientId, "marketing", choices.yes(choices.marketing()), notice.version(), now);
        return status(clientId);
    }

    @Transactional(readOnly = true)
    public Status status(UUID clientId) {
        Notice notice = currentNotice();
        String agreed = consents.findFirstByClientIdAndPurposeAndApplicationIdIsNullOrderByRecordedAtDesc(clientId, "service")
                .filter(Consent::getGranted).map(Consent::getNoticeVersion).orElse(null);
        boolean needs = !notice.version().equals(agreed);
        return new Status(notice.version(), agreed, needs, needs ? notice.changes() : null,
                granted(clientId, "health"), granted(clientId, "analytics"), granted(clientId, "marketing"));
    }

    private boolean granted(UUID clientId, String purpose) {
        return consents.findFirstByClientIdAndPurposeAndApplicationIdIsNullOrderByRecordedAtDesc(clientId, purpose)
                .map(Consent::getGranted).orElse(false);
    }

    private void save(UUID clientId, String purpose, boolean granted, String version, OffsetDateTime at) {
        Consent c = new Consent();
        c.setInsurerId(InsurerContext.require());
        c.setClientId(clientId);
        c.setPurpose(purpose);
        c.setGranted(granted);
        c.setNoticeVersion(version);
        c.setRecordedAt(at);
        consents.save(c);
    }
}
