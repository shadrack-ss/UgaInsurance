package ug.ugainsurance.claims;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.ApplicationViews.Beneficiary;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.applications.Policies.PolicyInfo;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.claims.ClaimViews.Applicant;
import ug.ugainsurance.claims.ClaimViews.ApproveInput;
import ug.ugainsurance.claims.ClaimViews.BeneficiaryContact;
import ug.ugainsurance.claims.ClaimViews.DeclineInput;
import ug.ugainsurance.claims.ClaimViews.DocsRequestInput;
import ug.ugainsurance.claims.ClaimViews.Document;
import ug.ugainsurance.claims.ClaimViews.Event;
import ug.ugainsurance.claims.ClaimViews.Finding;
import ug.ugainsurance.claims.ClaimViews.FindingInput;
import ug.ugainsurance.claims.ClaimViews.PendingDecline;
import ug.ugainsurance.claims.ClaimViews.PendingPayout;
import ug.ugainsurance.claims.ClaimViews.PolicyFacts;
import ug.ugainsurance.claims.ClaimViews.QueueRow;
import ug.ugainsurance.claims.ClaimViews.StaffClaim;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.domain.ClaimDocument;
import ug.ugainsurance.claims.domain.ClaimEvent;
import ug.ugainsurance.claims.domain.ClaimFinding;
import ug.ugainsurance.claims.infrastructure.ClaimEventRepository;
import ug.ugainsurance.claims.infrastructure.ClaimFindingRepository;
import ug.ugainsurance.claims.infrastructure.ClaimRepository;
import ug.ugainsurance.content.PublishedContent.ClaimType;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.Approvals;
import ug.ugainsurance.staff.HealthDataAccess;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * The claims officer's side (FR-S-02, UC-04, UC-07): the queue, taking a claim, asking for
 * documents (FR-C-10), recording what a loss adjuster found (FR-C-14), approving with an amount and
 * excess (FR-C-07), proposing a decline that cites the policy clause and needs a second officer
 * (FR-C-05, FR-C-11), and writing to the client (FR-C-06). A payout above the officer's limit stays
 * under assessment with an open approval for a claims manager. Claims with health content are
 * hidden from, and cannot be decided by, anyone without the health-data permission (FR-S-18).
 */
@Service
@Transactional
public class ClaimsDesk {

    /**
     * The roles that work claims. Finance can open one to record a payout but cannot decide it.
     */
    static final String[] DESK_ROLES = {Roles.CLAIMS_OFFICER, Roles.CLAIMS_MANAGER};
    /**
     * Who findings can be recorded for. They have no accounts here (FR-C-14, SDD 5.2.2); the claims officer
     * writes down what they report.
     */
    static final Set<String> PARTY_TYPES = Set.of("loss_adjuster", "loss_assessor", "investigator");

    private final ClaimRepository claims;
    private final ClaimEventRepository events;
    private final ClaimFindingRepository findings;
    private final ClaimStates states;
    private final ClaimParts parts;
    private final Policies policies;
    private final ClientDirectory clients;
    private final StaffDirectory staff;
    private final HealthDataAccess health;
    private final Approvals approvals;
    private final Notices notices;
    private final AuditLog audit;
    private final ClaimOutcomes outcomes;

    ClaimsDesk(ClaimRepository claims, ClaimEventRepository events, ClaimFindingRepository findings, ClaimStates states,
               ClaimParts parts, Policies policies, ClientDirectory clients, StaffDirectory staff, HealthDataAccess health,
               Approvals approvals, Notices notices, AuditLog audit, ClaimOutcomes outcomes) {
        this.claims = claims;
        this.events = events;
        this.findings = findings;
        this.states = states;
        this.parts = parts;
        this.policies = policies;
        this.clients = clients;
        this.staff = staff;
        this.health = health;
        this.approvals = approvals;
        this.notices = notices;
        this.audit = audit;
        this.outcomes = outcomes;
    }

    /** One claim in a client's record: the health details stay hidden from staff without the permission (FR-S-18). */
    public record ClientLine(UUID id, String claimNo, String typeLabel, String status, String stage, boolean healthHidden,
                             OffsetDateTime reportedAt) {
    }

    /** Every claim a client has made, newest first, for the client record (FR-S-12). */
    @Transactional(readOnly = true)
    public List<ClientLine> forClient(Actor actor, UUID clientId) {
        boolean sees = health.canSee(actor);
        return claims.findByClientIdOrderByReportedAtDesc(clientId).stream()
                .filter(c -> c.getInsurerId().equals(InsurerContext.require()))
                .map(c -> {
                    boolean hidden = Boolean.TRUE.equals(c.getHasHealth()) && !sees;
                    return new ClientLine(c.getId(), c.getClaimNo(), hidden ? "Health claim" : typeLabel(c), c.getStatus(),
                            staffStage(c.getStatus()), hidden, c.getReportedAt());
                }).toList();
    }

    /** Open claims oldest first; "decided" shows the last 30 days (Figma 70). */
    @Transactional(readOnly = true)
    public List<QueueRow> queue(Actor actor, String view) {
        Roles.require(actor, DESK_ROLES);
        UUID insurer = InsurerContext.require();
        String v = view == null ? "open" : view;
        List<Claim> list = switch (v) {
            case "decided" -> claims.findByInsurerIdAndStatusInAndDecidedAtAfterOrderByDecidedAtDesc(insurer,
                    Set.of(ClaimStates.APPROVED, ClaimStates.DECLINED, ClaimStates.PAID, ClaimStates.CLOSED), OffsetDateTime.now().minusDays(30));
            case "new" -> claims.findByInsurerIdAndStatusInOrderByReportedAtAsc(insurer, Set.of(ClaimStates.REPORTED));
            case "docs" -> claims.findByInsurerIdAndStatusInOrderByReportedAtAsc(insurer, Set.of(ClaimStates.DOCUMENTS_REQUESTED));
            case "decline" -> claims.findByInsurerIdAndStatusInOrderByReportedAtAsc(insurer, Set.of(ClaimStates.DECLINE_AWAITING));
            case "mine", "open" -> claims.findByInsurerIdAndStatusInOrderByReportedAtAsc(insurer, ClaimStates.OPEN);
            default -> throw ApiException.badRequest("unknown_view", "Choose open, mine, new, docs, decline or decided", "view");
        };
        boolean seesHealth = health.canSee(actor);
        Map<UUID, StaffDirectory.Person> people = staff.findAll(list.stream().map(Claim::getAssignedToId)
                .filter(java.util.Objects::nonNull).toList());
        List<QueueRow> out = new ArrayList<>();
        for (Claim c : list) {
            boolean mine = actor.id().equals(c.getAssignedToId());
            if ("mine".equals(v) && !mine) {
                continue;
            }
            StaffDirectory.Person to = c.getAssignedToId() == null ? null : people.get(c.getAssignedToId());
            boolean h = Boolean.TRUE.equals(c.getHasHealth());
            out.add(new QueueRow(c.getId(), c.getClaimNo(), clientName(c), productTitle(c), typeLabel(c), c.getStatus(),
                    staffStage(c.getStatus()), ClaimParts.waiting(c), Boolean.TRUE.equals(c.getLate()), overdue(c),
                    ClaimStates.DOCUMENTS_REQUESTED.equals(c.getStatus()), h, h && !seesHealth, to == null ? null : to.name(), mine,
                    h && !seesHealth ? null : c.getAmountClaimedUgx(), c.getTargetDueAt(), c.getReportedAt()));
        }
        return out;
    }

    public StaffClaim get(Actor actor, UUID id) {
        Roles.require(actor, Roles.CLAIMS_OFFICER, Roles.CLAIMS_MANAGER, Roles.FINANCE_OFFICER);
        Claim c = find(id);
        StaffClaim view = view(actor, c);
        if (view.health() && !view.healthHidden()) {
            audit.record(actor, "claim_health_viewed", "claims", c.getId(), Map.of());
            parts.markRead(c, "staff");
        } else if (!view.healthHidden()) {
            parts.markRead(c, "staff");
        }
        return view;
    }

    /** Takes an unassigned claim and starts assessing it; a health claim only with the permission. */
    public StaffClaim take(Actor actor, UUID id) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        if (c.getAssignedToId() != null && !c.getAssignedToId().equals(actor.id())) {
            throw ApiException.conflict("already_assigned", "Another officer has this claim");
        }
        mayHandle(actor, c);
        // A review is looked at by a different officer from the one who proposed the decline (FR-C-12)
        if (c.getReviewRequestedAt() != null && actor.id().equals(c.getDeclineProposedById())) {
            throw ApiException.forbidden("different_officer_required",
                    "The client asked for a review of your decision, so another officer must take this claim");
        }
        if (!Set.of(ClaimStates.REPORTED, ClaimStates.UNDER_ASSESSMENT, ClaimStates.DOCUMENTS_REQUESTED).contains(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "This claim cannot be taken now");
        }
        c.setAssignedToId(actor.id());
        if (ClaimStates.REPORTED.equals(c.getStatus())) {
            states.move(c, ClaimStates.UNDER_ASSESSMENT, actor, "claim_taken", null);
        } else {
            audit.record(actor, "claim_taken", "claims", c.getId(), Map.of());
        }
        return view(actor, claims.save(c));
    }

    /** Asks the client for documents; the target clock stops until they reply (FR-C-10). */
    public StaffClaim requestDocuments(Actor actor, UUID id, DocsRequestInput in) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayDecide(actor, c);
        String note = in == null || in.note() == null ? "" : in.note().trim();
        if (note.length() < 10 || note.length() > 1000) {
            throw ApiException.badRequest("invalid_note", "Say what is needed and why, in 10 to 1,000 characters", "note");
        }
        int days = in.dueDays() == null ? 7 : in.dueDays();
        if (days < 1 || days > 30) {
            throw ApiException.badRequest("invalid_due", "Give the client 1 to 30 days", "dueDays");
        }
        OffsetDateTime now = OffsetDateTime.now();
        c.setDocsRequestNote(note);
        c.setDocsRequestedAt(now);
        c.setDocsDueAt(now.plusDays(days));
        c.setDocsReplyNote(null);
        c.setDocsRepliedAt(null);
        states.move(c, ClaimStates.DOCUMENTS_REQUESTED, actor, "claim_documents_requested", null);
        claims.save(c);
        tell(c, "claim_documents_requested", "UgaInsurance: your insurer needs more documents for claim " + c.getClaimNo() + ". Open the app to see what.",
                "Your insurer needs more documents for claim " + c.getClaimNo() + ". See what is needed and add it.");
        return view(actor, c);
    }

    /** Records what a loss adjuster, assessor or investigator found; they have no accounts (FR-C-14). */
    public StaffClaim addFinding(Actor actor, UUID id, FindingInput in) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayHandle(actor, c);
        if (!actor.id().equals(c.getAssignedToId())) {
            throw ApiException.forbidden("not_assigned", "Take this claim first: it is not assigned to you");
        }
        if (!ClaimStates.OPEN.contains(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "This claim is no longer open");
        }
        if (in == null || in.partyType() == null || !PARTY_TYPES.contains(in.partyType())) {
            throw ApiException.badRequest("invalid_party", "Choose loss adjuster, loss assessor or investigator", "partyType");
        }
        String name = in.partyName() == null ? "" : in.partyName().trim();
        if (name.length() < 2 || name.length() > 120) {
            throw ApiException.badRequest("invalid_party_name", "Give the name of the person or firm", "partyName");
        }
        if (in.reportDate() == null || in.reportDate().isAfter(LocalDate.now(ClientClaims.KAMPALA))) {
            throw ApiException.badRequest("invalid_report_date", "Give the date of the report; it cannot be in the future", "reportDate");
        }
        String rec = in.recommendation() == null ? "" : in.recommendation().trim();
        if (rec.length() < 10 || rec.length() > 2000) {
            throw ApiException.badRequest("invalid_recommendation", "Write the recommendation, in 10 to 2,000 characters", "recommendation");
        }
        UUID fileId = null;
        if (in.reportDocumentId() != null) {
            fileId = parts.documentRows(c.getId()).stream().filter(d -> d.getId().equals(in.reportDocumentId()))
                    .map(ClaimDocument::getFileId).findFirst()
                    .orElseThrow(() -> ApiException.unprocessable("unknown_document", "Upload the report to this claim first", "reportDocumentId"));
        }
        ClaimFinding f = new ClaimFinding();
        f.setInsurerId(c.getInsurerId());
        f.setClaim(c);
        f.setPartyType(in.partyType());
        f.setPartyName(name);
        f.setReportDate(in.reportDate());
        f.setRecommendation(rec);
        f.setReportFileId(fileId);
        f.setRecordedById(actor.id());
        findings.save(f);
        audit.record(actor, "claim_finding_recorded", "claims", c.getId(), Map.of("party", in.partyType()));
        return view(actor, c);
    }

    /**
     * Approves with the loss assessed and the excess taken off (FR-C-07). Within the officer's
     * limit the claim is approved now. Above it the claim stays under assessment and a claims
     * manager is asked (FR-C-11).
     */
    public StaffClaim approve(Actor actor, UUID id, ApproveInput in) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayDecide(actor, c);
        if (!ClaimStates.UNDER_ASSESSMENT.equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "Only a claim under assessment can be approved");
        }
        if (c.getPayoutApprovalId() != null && c.getPendingLossUgx() != null) {
            throw ApiException.conflict("approval_pending", "A claims manager is already deciding this payout");
        }
        if (in == null || in.lossUgx() == null || in.lossUgx() < 1) {
            throw ApiException.badRequest("invalid_loss", "Enter the loss you assessed, in UGX", "lossUgx");
        }
        PolicyInfo p = policies.find(c.getPolicyId()).orElseThrow();
        long excess = in.excessUgx() == null ? p.excessUgx() : in.excessUgx();
        if (excess < 0 || excess > in.lossUgx()) {
            throw ApiException.badRequest("invalid_excess", "The excess is from 0 up to the loss", "excessUgx");
        }
        long payout = in.lossUgx() - excess;
        if (payout > p.sumInsuredUgx()) {
            throw ApiException.unprocessable("above_sum_insured", "The payout is more than the sum insured on this policy", "lossUgx");
        }
        if (payout <= staff.approvalLimit(actor.id())) {
            outcomes.approve(c, in.lossUgx(), excess, payout, actor);
            claims.save(c);
            return view(actor, c);
        }
        c.setPendingLossUgx(in.lossUgx());
        c.setPendingExcessUgx(excess);
        claims.save(c);
        var request = approvals.request(actor, ClaimPayoutApproval.ACTION, "claims", c.getId(), payout,
                "Payout of UGX " + payout + " on claim " + c.getClaimNo() + " is above the officer's limit");
        c.setPayoutApprovalId(request.id());
        audit.record(actor, "claim_payout_sent_for_approval", "claims", c.getId(), Map.of("payoutUgx", payout));
        return view(actor, claims.save(c));
    }

    /** Proposes a decline citing the policy clause; the client is told only once a second officer agrees (FR-C-11). */
    public StaffClaim proposeDecline(Actor actor, UUID id, DeclineInput in) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayDecide(actor, c);
        if (!ClaimStates.UNDER_ASSESSMENT.equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "Only a claim under assessment can be declined");
        }
        if (c.getPayoutApprovalId() != null && c.getPendingLossUgx() != null) {
            throw ApiException.conflict("approval_pending", "A payout for this claim is waiting for a claims manager");
        }
        String clause = in == null || in.clause() == null ? "" : in.clause().trim();
        if (clause.length() < 2 || clause.length() > 300) {
            throw ApiException.badRequest("clause_required", "Name the policy clause the decline relies on", "clause");
        }
        String reason = in.reason() == null ? "" : in.reason().trim();
        if (reason.length() < 20 || reason.length() > 1000) {
            throw ApiException.badRequest("invalid_reason", "Give the reason in plain words the client will understand (20 to 1,000 characters)", "reason");
        }
        c.setDecisionClause(clause);
        c.setDecisionReason(reason);
        c.setDeclineProposedById(actor.id());
        states.move(c, ClaimStates.DECLINE_AWAITING, actor, "claim_decline_proposed", null);
        claims.save(c);
        var request = approvals.request(actor, ClaimDeclineApproval.ACTION, "claims", c.getId(), null, reason);
        c.setDeclineApprovalId(request.id());
        return view(actor, claims.save(c));
    }

    /** The written reason shown to the client when a claim runs past its target (FR-C-05). */
    public StaffClaim writeDelayReason(Actor actor, UUID id, String reason) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayHandle(actor, c);
        if (!ClaimStates.OPEN.contains(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "This claim is no longer open");
        }
        String text = reason == null ? "" : reason.trim();
        if (text.length() < 10 || text.length() > 500) {
            throw ApiException.badRequest("invalid_reason", "Say why it is taking longer, in 10 to 500 characters", "reason");
        }
        c.setOverdueReason(text);
        c.setUpdatedAt(OffsetDateTime.now());
        audit.record(actor, "claim_delay_reason_written", "claims", c.getId(), Map.of());
        claims.save(c);
        tell(c, "claim_delay", "UgaInsurance: there is an update on claim " + c.getClaimNo() + ". Open the app to read it.",
                "There is an update on claim " + c.getClaimNo() + ": " + text);
        return view(actor, c);
    }

    /** Records that the payout was made; the mobile money payout itself comes later (FR-C-07). */
    public StaffClaim markPaid(Actor actor, UUID id, String reference) {
        Roles.require(actor, Roles.CLAIMS_MANAGER, Roles.FINANCE_OFFICER);
        Claim c = find(id);
        if (!ClaimStates.APPROVED.equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "Only an approved claim can be marked paid");
        }
        String ref = reference == null ? "" : reference.trim();
        if (ref.length() < 3 || ref.length() > 60) {
            throw ApiException.badRequest("invalid_reference", "Enter the payment reference, 3 to 60 characters", "reference");
        }
        c.setPaidAt(OffsetDateTime.now());
        c.setPaidReference(ref);
        states.move(c, ClaimStates.PAID, actor, "claim_paid", null);
        claims.save(c);
        tell(c, "claim_paid", "UgaInsurance: the payout for claim " + c.getClaimNo() + " has been made. Open the app for the details.",
                "The payout for claim " + c.getClaimNo() + " has been made.");
        return view(actor, c);
    }

    public StaffClaim message(Actor actor, UUID id, String body) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayHandle(actor, c);
        if (ClaimStates.CLOSED.equals(c.getStatus())) {
            throw ApiException.conflict("claim_closed", "This claim is closed");
        }
        parts.addMessage(c, actor, body);
        tell(c, "claim_message", "UgaInsurance: you have a message about claim " + c.getClaimNo() + ". Open the app to read it.",
                "You have a new message about claim " + c.getClaimNo() + ".");
        return view(actor, c);
    }

    /** An officer adds the adjuster's report or another document to the claim. */
    public StaffClaim upload(Actor actor, UUID id, String kind, byte[] bytes) {
        Roles.require(actor, DESK_ROLES);
        Claim c = find(id);
        mayHandle(actor, c);
        if (!actor.id().equals(c.getAssignedToId())) {
            throw ApiException.forbidden("not_assigned", "Take this claim first: it is not assigned to you");
        }
        PolicyInfo p = policies.find(c.getPolicyId()).orElseThrow();
        parts.addDocument(c, p.productId(), actor, kind, null, bytes, null, null, null);
        return view(actor, c);
    }

    // ---- shared with the approval handlers ----

    // ---- views ----

    private StaffClaim view(Actor actor, Claim c) {
        boolean seesHealth = health.canSee(actor);
        boolean h = Boolean.TRUE.equals(c.getHasHealth());
        boolean hidden = h && !seesHealth;
        PolicyInfo p = policies.find(c.getPolicyId()).orElseThrow();
        ClaimType type = parts.type(c, p.productId()).orElse(null);
        ClientDirectory.Person client = clients.find(c.getClientId()).orElse(null);
        List<ClaimDocument> docs = parts.documentRows(c.getId());
        List<Document> shown = hidden ? List.of() : parts.documents(docs, true);
        boolean mine = actor.id().equals(c.getAssignedToId());
        StaffDirectory.Person to = staff.find(c.getAssignedToId()).orElse(null);
        boolean open = ClaimStates.OPEN.contains(c.getStatus());
        boolean pendingPayout = c.getPayoutApprovalId() != null && c.getPendingLossUgx() != null;
        PendingDecline decline = null;
        if (ClaimStates.DECLINE_AWAITING.equals(c.getStatus())) {
            StaffDirectory.Person by = staff.find(c.getDeclineProposedById()).orElse(null);
            decline = new PendingDecline(by == null ? null : by.name(), c.getDecisionClause(), c.getDecisionReason(),
                    c.getDeclineApprovalId(), actor.id().equals(c.getDeclineProposedById()));
        }
        PendingPayout payout = pendingPayout ? new PendingPayout(c.getPendingLossUgx(), c.getPendingExcessUgx(),
                c.getPendingLossUgx() - c.getPendingExcessUgx(), c.getPayoutApprovalId()) : null;
        List<ClaimEvent> history = events.findByClaimIdOrderByAtAsc(c.getId());
        Map<UUID, StaffDirectory.Person> names = staff.findAll(history.stream().map(ClaimEvent::getActorStaffId)
                .filter(java.util.Objects::nonNull).toList());
        List<Event> eventViews = history.stream().map(e -> new Event(e.getFromStatus(), e.getToStatus(),
                "staff".equals(e.getActorType()) ? names.getOrDefault(e.getActorStaffId(), new StaffDirectory.Person(null, "Staff", null)).name()
                        : "client".equals(e.getActorType()) ? "Client" : "System", e.getReason(), e.getAt())).toList();
        List<Finding> findingViews = hidden ? List.of() : findings.findByClaimIdOrderByCreatedAtAsc(c.getId()).stream().map(f -> {
            StaffDirectory.Person by = staff.find(f.getRecordedById()).orElse(null);
            UUID docId = docs.stream().filter(d -> d.getFileId().equals(f.getReportFileId())).map(ClaimDocument::getId).findFirst().orElse(null);
            return new Finding(f.getId(), f.getPartyType(), f.getPartyName(), f.getReportDate(), f.getRecommendation(),
                    by == null ? null : by.name(), docId, f.getCreatedAt());
        }).toList();
        List<Beneficiary> people = policies.beneficiaries(c.getPolicyId());
        List<BeneficiaryContact> contacts = people.stream()
                .map(b -> new BeneficiaryContact((b.firstName() + " " + b.surname()).trim(), b.phone())).toList();
        boolean canDecide = mine && !hidden && ClaimStates.UNDER_ASSESSMENT.equals(c.getStatus()) && !pendingPayout;
        boolean canTake = open && c.getAssignedToId() == null && !hidden && !Set.of(ClaimStates.DECLINE_AWAITING, ClaimStates.APPROVED).contains(c.getStatus());
        return new StaffClaim(c.getId(), c.getClaimNo(), c.getType(), type == null ? c.getType() : type.label(), c.getStatus(),
                staffStage(c.getStatus()), client == null ? null : new Applicant(client.fullName(), client.phone(), client.language()),
                new PolicyFacts(p.id(), p.number(), p.status(), p.sumInsuredUgx(), p.excessUgx(), p.startDate(), p.endDate(), p.insuredSummary()),
                c.getIncidentAt(), hidden || c.getLocation() == null ? null : c.getLocation().getY(),
                hidden || c.getLocation() == null ? null : c.getLocation().getX(), hidden ? null : c.getDescription(),
                hidden ? null : c.getAmountClaimedUgx(), c.getDeadline(), Boolean.TRUE.equals(c.getLate()),
                Boolean.TRUE.equals(c.getOutsideCover()), h, hidden, to == null ? null : to.name(), mine, canTake, canDecide,
                ClaimStates.APPROVED.equals(c.getStatus()) && Roles.has(actor, Roles.CLAIMS_MANAGER, Roles.FINANCE_OFFICER),
                hidden ? null : parts.docsRequest(c), hidden ? List.of() : parts.checklist(type, docs), shown,
                hidden ? docs.size() : 0, findingViews,
                hidden ? List.of() : parts.messages(c, "staff"), hidden ? List.of() : people, hidden ? List.of() : contacts,
                eventViews, decline, payout, parts.decision(c),
                c.getOverdueReason(), ClaimParts.waiting(c), overdue(c), c.getTargetDueAt(), staff.approvalLimit(actor.id()),
                c.getPaidReference(), c.getReportedAt());
    }

    private void mayHandle(Actor actor, Claim c) {
        if (Boolean.TRUE.equals(c.getHasHealth()) && !health.canSee(actor)) {
            throw ApiException.forbidden("health_permission_required",
                    "This claim has health details; only an officer with the health-data permission can work on it");
        }
    }

    private void mayDecide(Actor actor, Claim c) {
        mayHandle(actor, c);
        if (!actor.id().equals(c.getAssignedToId())) {
            throw ApiException.forbidden("not_assigned", "Take this claim first: it is not assigned to you");
        }
    }

    private Claim find(UUID id) {
        return claims.findByIdAndInsurerId(id, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("claim_not_found", "No such claim"));
    }

    private static boolean overdue(Claim c) {
        return c.getTargetDueAt() != null && ClaimStates.OPEN.contains(c.getStatus())
                && !ClaimStates.DOCUMENTS_REQUESTED.equals(c.getStatus()) && OffsetDateTime.now().isAfter(c.getTargetDueAt());
    }

    static String staffStage(String status) {
        return switch (status) {
            case "reported" -> "New";
            case "documents_requested" -> "Waiting for the client";
            case "under_assessment" -> "Under assessment";
            case "decline_awaiting_approval" -> "Decline awaiting approval";
            case "approved" -> "Approved, to be paid";
            default -> status.replace('_', ' ');
        };
    }

    private String clientName(Claim c) {
        return clients.find(c.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client");
    }

    private String productTitle(Claim c) {
        return policies.find(c.getPolicyId()).map(PolicyInfo::productTitle).orElse("Cover");
    }

    private String typeLabel(Claim c) {
        return policies.find(c.getPolicyId()).flatMap(p -> parts.type(c, p.productId())).map(ClaimType::label).orElse(c.getType());
    }

    private void tell(Claim c, String template, String sms, String inApp) {
        clients.find(c.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), template, sms, inApp));
    }
}
