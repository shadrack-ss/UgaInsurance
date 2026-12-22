package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What the API returns about applications, to clients and to staff. */
public final class ApplicationViews {

    private ApplicationViews() {
    }

    /** Where to complain after a decline (FR-P-13, FR-L-07). */
    public static final String HOW_TO_COMPLAIN = "If you disagree, ask the insurer to review the decision first. You can then "
            + "complain to the Insurance Regulatory Authority (IRA) and appeal to the Insurance Appeals Tribunal.";

    public record BeneficiaryInput(String firstName, String middleName, String surname, String relationship,
                                   String phone, Integer sharePercent) {
    }

    public record Beneficiary(UUID id, String firstName, String middleName, String surname, String relationship,
                              String phone, int sharePercent) {
    }

    public record Document(UUID id, String fieldKey, String kind, String contentType, long sizeBytes,
                           OffsetDateTime takenAt, Double lat, Double lng, boolean health, String url,
                           OffsetDateTime createdAt) {
    }

    public record InfoRequest(String note, OffsetDateTime requestedAt, OffsetDateTime dueAt,
                              String reply, OffsetDateTime repliedAt) {
    }

    public record FrequencyOption(String frequency, long instalmentUgx, int payments, long totalUgx) {
    }

    public record Quote(UUID id, long premiumUgx, long sumInsuredUgx, long excessUgx, String insuredSummary,
                        Map<String, Object> terms, List<FrequencyOption> frequencyOptions, LocalDate coverStart,
                        LocalDate validUntil, String issuedBy, String issuedByRole, String status, OffsetDateTime createdAt) {
    }

    /**
     * Set on a renewal (FR-M-07): the policy it renews, with that year's price and cover to
     * compare against. The note says why the price or cover changed; coverChanged means the
     * policy wording has a newer version. servedTerms are lines that no longer apply because
     * their waiting period is over.
     */
    public record Renewal(UUID policyId, String policyNumber, LocalDate endsOn, long lastPremiumUgx,
                          long lastSumInsuredUgx, long lastExcessUgx, Map<String, Object> lastTerms,
                          UUID lastVersionId, boolean wordingChanged, List<String> servedTerms, String note) {
    }

    public record Decline(String reason, String guideline, LocalDate reapplyAfter, String howToComplain) {
    }

    /** One step of the stage tracker the client sees (FR-P-11). */
    public record Stage(String key, String label, String state) {
    }

    public record ClientApplication(UUID id, String number, UUID productId, String productTitle, String category,
                                    UUID contentVersionId, String status, String stage, List<Stage> stages,
                                    Map<String, Object> answers, String nationalId, List<Document> documents,
                                    String beneficiariesMode, List<Beneficiary> beneficiaries, List<String> missing,
                                    InfoRequest infoRequest, Quote quote, Decline decline,
                                    OffsetDateTime submittedAt, OffsetDateTime createdAt, OffsetDateTime updatedAt,
                                    Renewal renewal) {
    }

    public record ClientRow(UUID id, String number, UUID productId, String productTitle, String status, String stage,
                            OffsetDateTime updatedAt, UUID renewsPolicyId) {
    }

    // ---- sign (Day 6) ----

    /** Where signing stands: the code goes to the client's registered number (FR-P-07). */
    public record Signing(String phone, OffsetDateTime sentAt, OffsetDateTime expiresAt, int triesLeft,
                          OffsetDateTime lockedUntil, OffsetDateTime resendAt) {
    }

    public record PolicyRef(UUID id, String number, String status, long firstPaymentUgx) {
    }

    /**
     * The one-screen summary the client confirms and signs (FR-P-05): what is insured, the cover,
     * what they pay and how often, what is not covered, who is paid, and the content version.
     */
    public record Summary(UUID applicationId, String number, String productTitle, String category, String status,
                          UUID versionId, Quote quote, String frequency, Long firstPaymentUgx, LocalDate coverStart,
                          LocalDate coverEnd, String beneficiariesMode, List<Beneficiary> beneficiaries,
                          OffsetDateTime confirmedAt, boolean quoteExpired, Signing signing, PolicyRef policy, Renewal renewal) {
    }

    // ---- staff ----

    public record Reading(int readPercent, int understood, int checks) {
    }

    public record QueueRow(UUID id, String number, String client, String product, Reading reading, String status,
                           String stage, long waitingSeconds, boolean clockPaused, OffsetDateTime submittedAt,
                           String assignedTo, boolean mine, boolean health, boolean healthHidden) {
    }

    public record Answer(String key, String label, String type, boolean materialFact, boolean health, Object value,
                         boolean hidden) {
    }

    public record Event(String from, String to, String actor, String note, OffsetDateTime at) {
    }

    public record PendingDecline(String proposedBy, String reason, String guideline, LocalDate reapplyAfter,
                                 UUID approvalId, boolean mine) {
    }

    public record Applicant(String name, String phone, String language, String nationalId) {
    }

    public record StaffApplication(UUID id, String number, UUID productId, String product, String category,
                                   String status, String stage, Applicant applicant, List<Answer> answers,
                                   List<Document> documents, int hiddenDocuments, String beneficiariesMode,
                                   List<Beneficiary> beneficiaries, Reading reading, InfoRequest infoRequest,
                                   List<Quote> quotes, PendingDecline pendingDecline, Decline decline,
                                   List<Event> events, boolean health, boolean healthHidden, String assignedTo,
                                   boolean mine, boolean canTake, boolean canDecide, boolean canRequestInfo,
                                   List<FrequencyOption> frequencyPreview, Map<String, List<String>> suggestedTerms,
                                   long waitingSeconds, OffsetDateTime submittedAt, Renewal renewal) {
    }

    public record QuoteInput(Long premiumUgx, Long sumInsuredUgx, Long excessUgx, String insuredSummary,
                             List<String> benefits, List<String> limits, List<String> conditions, List<String> exclusions,
                             LocalDate coverStart, Integer validDays, String renewalNote) {
    }

    public record InfoInput(String note, Integer dueDays) {
    }

    public record DeclineInput(String reason, String guideline, LocalDate reapplyAfter) {
    }
}
