package ug.ugainsurance.claims;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.PrecisionModel;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.Policies;
import ug.ugainsurance.applications.Policies.PolicyInfo;
import ug.ugainsurance.claims.ClaimViews.ClientClaim;
import ug.ugainsurance.claims.ClaimViews.ClientRow;
import ug.ugainsurance.claims.ClaimViews.Guide;
import ug.ugainsurance.claims.ClaimViews.GuideType;
import ug.ugainsurance.claims.ClaimViews.ReportInput;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.domain.ClaimDocument;
import ug.ugainsurance.claims.infrastructure.ClaimRepository;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.content.PublishedContent.ClaimRules;
import ug.ugainsurance.content.PublishedContent.ClaimType;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

/**
 * A client reporting and following a claim (UC-04): the guide with the deadline and checklist
 * (FR-C-01, FR-C-02), reporting with a draft ID so a retry never makes a second claim, photos and
 * documents (FR-C-03), answering a request for documents (FR-C-10), messages (FR-C-06) and the
 * stages (FR-C-04). A late claim is accepted and marked late; it is never declined for lateness
 * by the system (SDD 3.2.4).
 */
@Service
@Transactional
public class ClientClaims {

    /**
     * Dates are counted in Ugandan time, not the server's: a claim reported at 1 a.m. on the 31st is the 31st
     * by the client's calendar, and that decides whether it is late.
     */
    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");
    /**
     * A claim can be reported while the policy is active or in its grace period after a missed instalment.
     * Awaiting payment, paused and cancelled policies give no cover.
     */
    // An ended policy stays claimable, for something that happened during its year
    static final Set<String> CLAIMABLE = Set.of("active", "grace_period", "expired");
    /**
     * What the phone makes for a draft: 8 to 64 letters, digits, "-" and "_". Nothing else is accepted, so the
     * ID can never be a path or a query.
     */
    /**
     * Days after a decline in which the client can ask for a review, and after which an undisputed declined claim
     * closes (SRS FR-C-12). Thirty matches the complaint reply time the insurer already promises.
     */
    static final int REVIEW_WINDOW_DAYS = 30;

    private static final Pattern DRAFT_ID = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    /**
     * Longitude and latitude in GPS terms (SRID 4326), the system the {@code geography} columns use.
     */
    private static final GeometryFactory GEO = new GeometryFactory(new PrecisionModel(), 4326);

    private final ClaimRepository claims;
    private final ClaimStates states;
    private final ClaimParts parts;
    private final Policies policies;
    private final PublishedContent content;
    private final ClientDirectory clients;
    private final Notices notices;
    private final JdbcTemplate jdbc;

    ClientClaims(ClaimRepository claims, ClaimStates states, ClaimParts parts, Policies policies, PublishedContent content,
                 ClientDirectory clients, Notices notices, JdbcTemplate jdbc) {
        this.claims = claims;
        this.states = states;
        this.parts = parts;
        this.policies = policies;
        this.content = content;
        this.clients = clients;
        this.notices = notices;
        this.jdbc = jdbc;
    }

    /** Deadline and checklist first (FR-C-02): the days left are counted from the day it happened. */
    @Transactional(readOnly = true)
    public Guide guide(UUID clientId, UUID policyId, LocalDate incidentDate) {
        PolicyInfo p = policies.forClient(clientId, policyId);
        ClaimRules rules = content.claimRules(p.productId()).orElseThrow();
        boolean canClaim = CLAIMABLE.contains(p.status());
        String why = canClaim ? null : "awaiting_payment".equals(p.status())
                ? "Your cover starts when the first payment is confirmed. You can report a claim after that."
                : "This policy is not in force, so a claim cannot be reported on it. Contact your insurer.";
        LocalDate today = LocalDate.now(KAMPALA);
        LocalDate deadline = null;
        Integer left = null;
        boolean outside = false;
        if (incidentDate != null) {
            if (incidentDate.isAfter(today)) {
                throw ApiException.unprocessable("incident_in_future", "The date it happened cannot be in the future", "incidentDate");
            }
            deadline = incidentDate.plusDays(rules.noticeDays());
            left = (int) ChronoUnit.DAYS.between(today, deadline);
            outside = incidentDate.isBefore(p.startDate()) || incidentDate.isAfter(p.endDate());
        }
        return new Guide(p.id(), p.number(), p.productTitle(), rules.noticeDays(), p.startDate(), p.endDate(), canClaim, why,
                incidentDate, deadline, left, left != null && left < 0, left != null && left >= 0 && left <= 3, outside,
                rules.types().stream().map(t -> new GuideType(t.code(), t.label(), t.description(), t.health(), t.checklist())).toList());
    }

    /**
     * Reports a claim. The phone's draft ID makes this safe to send twice: the second call returns
     * the claim already made (FR-C-03, SDD 3.5).
     */
    public ClientClaim report(UUID clientId, ReportInput in) {
        if (in == null || in.clientDraftId() == null || !DRAFT_ID.matcher(in.clientDraftId()).matches()) {
            throw ApiException.badRequest("invalid_draft_id", "Send the draft ID the phone made for this claim", "clientDraftId");
        }
        var existing = claims.findByClientIdAndClientDraftId(clientId, in.clientDraftId());
        if (existing.isPresent()) {
            return view(existing.get());
        }
        if (in.policyId() == null) {
            throw ApiException.badRequest("policy_required", "Choose the policy this claim is on", "policyId");
        }
        PolicyInfo p = policies.forClient(clientId, in.policyId());
        if (!CLAIMABLE.contains(p.status())) {
            throw ApiException.conflict("policy_not_in_force", guide(clientId, p.id(), null).cannotClaimReason());
        }
        ClaimRules rules = content.claimRules(p.productId()).orElseThrow();
        ClaimType type = rules.types().stream().filter(t -> t.code().equals(in.type())).findFirst()
                .orElseThrow(() -> ApiException.unprocessable("unknown_claim_type", "Choose what happened", "type"));
        OffsetDateTime now = OffsetDateTime.now();
        if (in.incidentAt() == null || in.incidentAt().isAfter(now.plusMinutes(10))) {
            throw ApiException.unprocessable("invalid_incident_time", "Say when it happened; it cannot be in the future", "incidentAt");
        }
        if (in.incidentAt().isBefore(now.minusYears(2))) {
            throw ApiException.unprocessable("incident_too_old", "This happened more than 2 years ago. Contact your insurer.", "incidentAt");
        }
        String description = in.description() == null ? "" : in.description().trim();
        if (description.length() < 20 || description.length() > 2000) {
            throw ApiException.badRequest("invalid_description", "Tell us what happened, in 20 to 2,000 characters", "description");
        }
        if (in.amountClaimedUgx() != null && (in.amountClaimedUgx() < 0 || in.amountClaimedUgx() > 100_000_000_000L)) {
            throw ApiException.badRequest("invalid_amount", "Check the amount you are claiming", "amountClaimedUgx");
        }
        if ((in.lat() == null) != (in.lng() == null) || (in.lat() != null && (in.lat() < -90 || in.lat() > 90 || in.lng() < -180 || in.lng() > 180))) {
            throw ApiException.badRequest("invalid_location", "The place it happened is not valid", "lat");
        }
        LocalDate incidentDay = in.incidentAt().atZoneSameInstant(KAMPALA).toLocalDate();
        LocalDate today = LocalDate.now(KAMPALA);
        Claim c = new Claim();
        c.setInsurerId(InsurerContext.require());
        c.setPolicyId(p.id());
        c.setClientId(clientId);
        c.setClaimNo("CLM-" + today.getYear() + "-" + jdbc.queryForObject("select nextval('claim_number_seq')", Long.class));
        c.setClientDraftId(in.clientDraftId());
        c.setType(type.code());
        c.setIncidentAt(in.incidentAt());
        c.setDescription(description);
        c.setAmountClaimedUgx(in.amountClaimedUgx());
        c.setDeadline(incidentDay.plusDays(rules.noticeDays()));
        c.setLate(today.isAfter(c.getDeadline()));
        c.setOutsideCover(incidentDay.isBefore(p.startDate()) || incidentDay.isAfter(p.endDate()));
        c.setHasHealth(type.health());
        c.setReportedAt(now);
        c.setStageEnteredAt(now);
        c.setTargetDueAt(now.plusDays(2));
        if (in.lat() != null) {
            c.setLocation(GEO.createPoint(new Coordinate(in.lng(), in.lat())));
        }
        c = claims.saveAndFlush(c);
        states.record(c, Actor.client(clientId), "claim_reported");
        tell(c, "claim_received", "UgaInsurance: we received your claim " + c.getClaimNo() + ". Open the app to follow it.",
                "We received your claim " + c.getClaimNo() + ". An officer will look at it soon.");
        return view(c);
    }

    @Transactional(readOnly = true)
    public List<ClientRow> mine(UUID clientId) {
        return claims.findByClientIdOrderByReportedAtDesc(clientId).stream().filter(c -> c.getInsurerId().equals(InsurerContext.require()))
                .map(c -> new ClientRow(c.getId(), c.getClaimNo(), productTitle(c), typeLabel(c), c.getStatus(),
                        ClaimParts.clientStage(c), Boolean.TRUE.equals(c.getLate()), c.getReportedAt(), parts.unread(c, "client")))
                .toList();
    }

    /** A claim's number, for other modules that show one (a complaint about it). */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Optional<String> number(UUID claimId) {
        return claims.findByIdAndInsurerId(claimId, InsurerContext.require()).map(Claim::getClaimNo);
    }

    public ClientClaim get(UUID clientId, UUID id) {
        Claim c = own(clientId, id);
        parts.markRead(c, "client");
        return view(c);
    }

    public ClientClaim upload(UUID clientId, UUID id, String kind, String requirementKey, byte[] bytes,
                              OffsetDateTime takenAt, Double lat, Double lng) {
        Claim c = own(clientId, id);
        if (!ClaimStates.CLIENT_CAN_ADD.contains(c.getStatus())) {
            throw ApiException.conflict("claim_not_open", "Files can no longer be added to this claim");
        }
        PolicyInfo p = policies.forClient(clientId, c.getPolicyId());
        ClaimDocument d = parts.addDocument(c, p.productId(), Actor.client(clientId), kind, requirementKey, bytes, takenAt, lat, lng);
        if (Boolean.TRUE.equals(d.getIsHealth()) && !Boolean.TRUE.equals(c.getHasHealth())) {
            c.setHasHealth(true);
            claims.save(c);
        }
        return view(c);
    }

    /** The client says the documents asked for are added; the officer's clock starts again (FR-C-10). */
    public ClientClaim reply(UUID clientId, UUID id, String note) {
        Claim c = own(clientId, id);
        if (!ClaimStates.DOCUMENTS_REQUESTED.equals(c.getStatus())) {
            throw ApiException.conflict("no_request_open", "Nothing is waiting for you on this claim");
        }
        String text = note == null ? "" : note.trim();
        if (text.length() > 1000) {
            throw ApiException.badRequest("invalid_note", "Keep the note under 1,000 characters", "note");
        }
        boolean added = parts.documentRows(c.getId()).stream().anyMatch(d -> d.getCreatedAt() != null
                && d.getUploadedByStaffId() == null && d.getCreatedAt().isAfter(c.getDocsRequestedAt()));
        if (!added && text.length() < 10) {
            throw ApiException.unprocessable("nothing_added", "Add the documents asked for, or write why you cannot", "note");
        }
        c.setDocsReplyNote(text.isEmpty() ? null : text);
        c.setDocsRepliedAt(OffsetDateTime.now());
        states.move(c, ClaimStates.UNDER_ASSESSMENT, Actor.client(clientId), "claim_documents_sent", null);
        claims.save(c);
        return view(c);
    }

    public ClientClaim message(UUID clientId, UUID id, String body) {
        Claim c = own(clientId, id);
        if (ClaimStates.CLOSED.equals(c.getStatus())) {
            throw ApiException.conflict("claim_closed", "This claim is closed. Start a new message from your insurer's contact page.");
        }
        parts.addMessage(c, Actor.client(clientId), body);
        return view(c);
    }

    /**
     * The client can ask for a second look at a declined claim for 30 days after the decision (FR-C-12). It
     * reopens the claim for a different officer. Asking again is refused: one review per decision.
     */
    public ClientClaim requestReview(UUID clientId, UUID id, String why) {
        Claim c = own(clientId, id);
        if (!ClaimStates.DECLINED.equals(c.getStatus()) || reviewUntil(c) == null) {
            throw ApiException.conflict("review_not_possible", c.getReviewRequestedAt() != null
                    ? "A review of this decision was already asked for"
                    : "A review can only be asked for within " + REVIEW_WINDOW_DAYS + " days of a declined claim");
        }
        String text = why == null ? "" : why.trim();
        if (text.length() < 10 || text.length() > 1000) {
            throw ApiException.badRequest("invalid_reason", "Say what you want looked at again, in 10 to 1,000 characters", "why");
        }
        c.setReviewRequestedAt(OffsetDateTime.now());
        c.setAssignedToId(null);
        // The old reason and clause stay on the record; the new officer writes a fresh decision
        states.move(c, ClaimStates.UNDER_ASSESSMENT, Actor.client(clientId), "claim_review_requested", text);
        claims.save(c);
        return view(c);
    }

    /** Until when a review can be asked for; null when it cannot (not declined, already asked, or too late). */
    static OffsetDateTime reviewUntil(Claim c) {
        if (!ClaimStates.DECLINED.equals(c.getStatus()) || c.getReviewRequestedAt() != null || c.getDecidedAt() == null) {
            return null;
        }
        OffsetDateTime until = c.getDecidedAt().plusDays(REVIEW_WINDOW_DAYS);
        return until.isAfter(OffsetDateTime.now()) ? until : null;
    }

    // ---- views ----

    private ClientClaim view(Claim c) {
        PolicyInfo p = policies.find(c.getPolicyId()).orElseThrow();
        ClaimType type = parts.type(c, p.productId()).orElse(null);
        List<ClaimDocument> docs = parts.documentRows(c.getId());
        boolean open = ClaimStates.CLIENT_CAN_ADD.contains(c.getStatus());
        return new ClientClaim(c.getId(), c.getClaimNo(), p.id(), p.number(), p.productTitle(), c.getType(),
                type == null ? c.getType() : type.label(), c.getStatus(), ClaimParts.clientStage(c), ClaimParts.stages(c),
                c.getIncidentAt(), c.getDescription(), c.getAmountClaimedUgx(), c.getDeadline(), Boolean.TRUE.equals(c.getLate()),
                c.getReportedAt(), parts.docsRequest(c), parts.checklist(type, docs), parts.documents(docs, true),
                parts.messages(c, "client"), parts.decision(c), c.getOverdueReason(), open,
                !ClaimStates.CLOSED.equals(c.getStatus()), policies.beneficiaries(c.getPolicyId()),
                c.getUpdatedAt() == null ? c.getReportedAt() : c.getUpdatedAt(), reviewUntil(c),
                c.getReviewRequestedAt() != null);
    }

    private Claim own(UUID clientId, UUID id) {
        return claims.findByIdAndInsurerId(id, InsurerContext.require()).filter(c -> c.getClientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("claim_not_found", "No such claim"));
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
