package ug.ugainsurance.claims;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import ug.ugainsurance.applications.ApplicationViews.Beneficiary;
import ug.ugainsurance.content.PublishedContent.ClaimCheckItem;

/** What the claims API returns, to clients and to staff. */
public final class ClaimViews {

    private ClaimViews() {
    }

    /** Where to complain after a decline (FR-C-05, FR-C-12). */
    public static final String HOW_TO_COMPLAIN = "If you disagree, ask the insurer to review the decision within 30 days. You can then "
            + "complain to the Insurance Regulatory Authority (IRA) and appeal to the Insurance Appeals Tribunal.";

    // ---- inputs ----

    public record ReportInput(String clientDraftId, UUID policyId, String type, OffsetDateTime incidentAt, Double lat,
                              Double lng, String description, Long amountClaimedUgx) {
    }

    public record ReplyInput(String note) {
    }

    public record MessageInput(String body) {
    }

    public record DocsRequestInput(String note, Integer dueDays) {
    }

    public record ApproveInput(Long lossUgx, Long excessUgx) {
    }

    public record DeclineInput(String clause, String reason) {
    }

    public record FindingInput(String partyType, String partyName, LocalDate reportDate, String recommendation,
                               UUID reportDocumentId) {
    }

    public record PaidInput(String reference) {
    }

    public record DelayInput(String reason) {
    }

    // ---- the guide (FR-C-01, FR-C-02) ----

    public record GuideType(String code, String label, String description, boolean health, List<ClaimCheckItem> checklist) {
    }

    /**
     * The first screen of reporting: how long the client has, counted from the day it happened,
     * and what to bring for each kind of claim.
     */
    public record Guide(UUID policyId, String policyNumber, String productTitle, int noticeDays, LocalDate coverStart,
                        LocalDate coverEnd, boolean canClaim, String cannotClaimReason, LocalDate incidentDate,
                        LocalDate deadline, Integer daysLeft, boolean late, boolean deadlineSoon, boolean outsideCover,
                        List<GuideType> types) {
    }

    // ---- shared pieces ----

    public record ChecklistLine(String key, String label, String kind, boolean required, boolean photo, boolean provided) {
    }

    public record Document(UUID id, String kind, String requirementKey, String contentType, long sizeBytes,
                           OffsetDateTime takenAt, Double lat, Double lng, boolean health, String addedBy, String url,
                           OffsetDateTime createdAt) {
    }

    public record Msg(UUID id, String senderType, String senderName, String body, OffsetDateTime sentAt, boolean mine,
                      boolean read) {
    }

    public record Stage(String key, String label, String state) {
    }

    public record DocsRequest(String note, OffsetDateTime requestedAt, OffsetDateTime dueAt, String reply,
                              OffsetDateTime repliedAt) {
    }

    public record Decision(String outcome, Long amountApprovedUgx, Long excessUgx, Long assessedLossUgx, String clause,
                           String reason, String howToComplain, OffsetDateTime decidedAt, OffsetDateTime paidAt) {
    }

    public record Event(String from, String to, String by, String reason, OffsetDateTime at) {
    }

    // ---- the client's side ----

    public record ClientRow(UUID id, String claimNo, String productTitle, String typeLabel, String status, String stage,
                            boolean late, OffsetDateTime reportedAt, int unreadMessages) {
    }

    public record ClientClaim(UUID id, String claimNo, UUID policyId, String policyNumber, String productTitle,
                              String type, String typeLabel, String status, String stage, List<Stage> stages,
                              OffsetDateTime incidentAt, String description, Long amountClaimedUgx, LocalDate deadline,
                              boolean late, OffsetDateTime reportedAt, DocsRequest docsRequest, List<ChecklistLine> checklist,
                              List<Document> documents, List<Msg> messages, Decision decision, String delayReason,
                              boolean canAddFiles, boolean canMessage, List<Beneficiary> beneficiaries,
                              OffsetDateTime updatedAt, OffsetDateTime reviewUntil, boolean reviewRequested) {
    }

    // ---- the staff side ----

    public record QueueRow(UUID id, String claimNo, String clientName, String productTitle, String typeLabel,
                           String status, String stage, long waitingSeconds, boolean late, boolean overdue,
                           boolean docsRequested, boolean health, boolean healthHidden, String assignedTo, boolean mine,
                           Long amountClaimedUgx, OffsetDateTime targetDueAt, OffsetDateTime reportedAt) {
    }

    public record Applicant(String name, String phone, String language) {
    }

    public record PolicyFacts(UUID id, String number, String status, long sumInsuredUgx, long excessUgx, LocalDate startDate,
                              LocalDate endDate, String insuredSummary) {
    }

    public record Finding(UUID id, String partyType, String partyName, LocalDate reportDate, String recommendation,
                          String recordedBy, UUID reportDocumentId, OffsetDateTime createdAt) {
    }

    /** A decline proposed by one officer, waiting for a second (FR-C-11). */
    public record PendingDecline(String proposedBy, String clause, String reason, UUID approvalId, boolean mine) {
    }

    /** A payout above the officer's limit, waiting for a claims manager (FR-C-11). */
    public record PendingPayout(long lossUgx, long excessUgx, long payoutUgx, UUID approvalId) {
    }

    public record StaffClaim(UUID id, String claimNo, String type, String typeLabel, String status, String stage,
                             Applicant applicant, PolicyFacts policy, OffsetDateTime incidentAt, Double lat, Double lng,
                             String description, Long amountClaimedUgx, LocalDate deadline, boolean late,
                             boolean outsideCover, boolean health, boolean healthHidden, String assignedTo, boolean mine,
                             boolean canTake, boolean canDecide, boolean canMarkPaid, DocsRequest docsRequest,
                             List<ChecklistLine> checklist, List<Document> documents, int hiddenDocuments,
                             List<Finding> findings, List<Msg> messages, List<Beneficiary> beneficiaries,
                             List<BeneficiaryContact> beneficiaryContacts, List<Event> events, PendingDecline pendingDecline,
                             PendingPayout pendingPayout, Decision decision, String delayReason, long waitingSeconds,
                             boolean overdue, OffsetDateTime targetDueAt, long yourLimitUgx, String paidReference,
                             OffsetDateTime reportedAt) {
    }

    public record BeneficiaryContact(String name, String phone) {
    }
}
