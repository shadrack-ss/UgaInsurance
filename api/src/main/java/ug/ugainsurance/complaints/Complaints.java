package ug.ugainsurance.complaints;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.claims.ClientClaims;
import ug.ugainsurance.complaints.domain.Complaint;
import ug.ugainsurance.complaints.infrastructure.ComplaintRepository;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * Complaints (FR-S-14): a client writes one, it joins a queue with a date by which a reply is due, a person
 * writes the answer, and a complaint nobody can settle goes to the principal officer. The client is always
 * shown how to take it to the Insurance Regulatory Authority if the answer does not satisfy them.
 *
 * <p>The reply-by date is stored on the complaint when it is made, so changing the target later never moves a
 * date a client was already given. A complaint that is open or escalated and past its date is shown as
 * overdue in the queue and on the waiting board (the alert the plan asks for).
 */
@Service
@Transactional
public class Complaints {

    /**
     * Days from receipt to a written reply. A placeholder until the insurer states its own target; one constant
     * so changing it is one line.
     */
    static final int REPLY_DAYS = 14;

    /** A complaint within this many days of its date is shown as due soon. */
    static final int DUE_SOON_DAYS = 3;

    /** Who works the queue. The claims manager owns claim disputes; the compliance officer is the data protection officer. */
    static final String[] HANDLERS = {Roles.COMPLIANCE_OFFICER, Roles.CLAIMS_MANAGER, Roles.ADMINISTRATOR};

    static final Set<String> OPEN = Set.of("open", "escalated");

    static final ZoneId KAMPALA = ZoneId.of("Africa/Kampala");

    /** What the client reads when the answer is not enough. The authority's own contact details are the insurer's to add. */
    static final String IRA_NOTE = "If you are not satisfied with our answer, you can take your complaint to the Insurance Regulatory Authority of Uganda (IRA).";

    public record ClientView(UUID id, String ref, String body, String status, String stage, LocalDate replyBy, String response,
                             OffsetDateTime respondedAt, String claimNo, String ifNotSatisfied, OffsetDateTime createdAt) {
    }

    public record Row(UUID id, String ref, String clientName, String preview, String status, LocalDate replyBy, boolean dueSoon,
                      boolean overdue, String handledBy, OffsetDateTime createdAt) {
    }

    public record Detail(UUID id, String ref, String clientName, String clientPhone, String body, String status, LocalDate replyBy,
                         boolean dueSoon, boolean overdue, String response, String handledBy, String escalatedTo,
                         OffsetDateTime escalatedAt, OffsetDateTime respondedAt, UUID claimId, OffsetDateTime createdAt,
                         boolean canRespond, boolean canEscalate, boolean canClose) {
    }

    private final ComplaintRepository complaints;
    private final ClientDirectory clients;
    private final ClientClaims claims;
    private final StaffDirectory staff;
    private final Notices notices;
    private final AuditLog audit;

    Complaints(ComplaintRepository complaints, ClientDirectory clients, ClientClaims claims, StaffDirectory staff, Notices notices,
               AuditLog audit) {
        this.complaints = complaints;
        this.clients = clients;
        this.claims = claims;
        this.staff = staff;
        this.notices = notices;
        this.audit = audit;
    }

    // ---- the client's side ----

    public ClientView make(UUID clientId, String body, UUID claimId) {
        String text = body == null ? "" : body.trim();
        if (text.length() < 20 || text.length() > 2000) {
            throw ApiException.badRequest("invalid_complaint", "Tell us what went wrong, in 20 to 2,000 characters", "body");
        }
        if (claimId != null) {
            claims.get(clientId, claimId); // 404 unless it is this client's own claim
        }
        Complaint c = new Complaint();
        c.setInsurerId(InsurerContext.require());
        c.setClientId(clientId);
        c.setClaimId(claimId);
        c.setBody(text);
        c.setReplyBy(LocalDate.now(KAMPALA).plusDays(REPLY_DAYS));
        c = complaints.save(c);
        audit.record(Actor.client(clientId), "complaint_made", "complaints", c.getId(), Map.of());
        Complaint saved = c;
        clients.find(clientId).ifPresent(p -> notices.tell(p.id(), p.phone(), "complaint_received",
                "UgaInsurance: we have your complaint. We will reply by " + saved.getReplyBy() + ".",
                "We have your complaint. We will reply by " + saved.getReplyBy() + "."));
        return clientView(c);
    }

    @Transactional(readOnly = true)
    public List<ClientView> mine(UUID clientId) {
        return complaints.findByClientIdAndInsurerIdOrderByCreatedAtDesc(clientId, InsurerContext.require()).stream().map(this::clientView).toList();
    }

    @Transactional(readOnly = true)
    public ClientView mine(UUID clientId, UUID id) {
        return clientView(own(clientId, id));
    }

    // ---- the staff side ----

    /** The queue, soonest reply-by first. Views: open (open and escalated), answered, all. */
    @Transactional(readOnly = true)
    public List<Row> queue(Actor actor, String view) {
        Roles.require(actor, HANDLERS);
        UUID insurer = InsurerContext.require();
        List<Complaint> list = switch (view == null ? "open" : view) {
            case "open" -> complaints.findByInsurerIdAndStatusInOrderByReplyByAsc(insurer, OPEN);
            case "answered" -> complaints.findByInsurerIdAndStatusInOrderByReplyByAsc(insurer, Set.of("answered", "closed"));
            case "all" -> complaints.findByInsurerIdOrderByCreatedAtDesc(insurer);
            default -> throw ApiException.badRequest("unknown_view", "Choose open, answered or all", "view");
        };
        Map<UUID, StaffDirectory.Person> people = staff.findAll(list.stream().map(Complaint::getHandledById)
                .filter(java.util.Objects::nonNull).toList());
        return list.stream().map(c -> new Row(c.getId(), ref(c), name(c), preview(c.getBody()), c.getStatus(), c.getReplyBy(),
                dueSoon(c), overdue(c), c.getHandledById() == null || !people.containsKey(c.getHandledById()) ? null
                        : people.get(c.getHandledById()).name(), c.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public Detail get(Actor actor, UUID id) {
        Roles.require(actor, HANDLERS);
        return detail(find(id));
    }

    public Detail respond(Actor actor, UUID id, String response) {
        Roles.require(actor, HANDLERS);
        Complaint c = find(id);
        if (!OPEN.contains(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "This complaint is already answered");
        }
        String text = response == null ? "" : response.trim();
        if (text.length() < 20 || text.length() > 2000) {
            throw ApiException.badRequest("invalid_response", "Write the reply the client will read, in 20 to 2,000 characters", "response");
        }
        c.setResponse(text);
        c.setStatus("answered");
        c.setHandledById(actor.id());
        c.setRespondedAt(OffsetDateTime.now());
        c.setUpdatedAt(OffsetDateTime.now());
        complaints.save(c);
        audit.record(actor, "complaint_answered", "complaints", c.getId(), Map.of());
        clients.find(c.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), "complaint_answered",
                "UgaInsurance: we have replied to your complaint. Open the app to read it.",
                "We have replied to your complaint. Open it to read the answer."));
        return detail(c);
    }

    /** Sends a complaint the team cannot settle to the principal officer, who may have no account here. */
    public Detail escalate(Actor actor, UUID id, String to) {
        Roles.require(actor, HANDLERS);
        Complaint c = find(id);
        if (!"open".equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "Only an open complaint can be escalated");
        }
        String who = to == null ? "" : to.trim();
        if (who.length() < 3 || who.length() > 120) {
            throw ApiException.badRequest("invalid_officer", "Say who it goes to, for example the principal officer's name", "to");
        }
        c.setStatus("escalated");
        c.setEscalatedTo(who);
        c.setEscalatedAt(OffsetDateTime.now());
        c.setHandledById(actor.id());
        c.setUpdatedAt(OffsetDateTime.now());
        complaints.save(c);
        audit.record(actor, "complaint_escalated", "complaints", c.getId(), Map.of("to", who));
        return detail(c);
    }

    public Detail close(Actor actor, UUID id) {
        Roles.require(actor, HANDLERS);
        Complaint c = find(id);
        if (!"answered".equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "Answer the complaint before closing it");
        }
        c.setStatus("closed");
        c.setUpdatedAt(OffsetDateTime.now());
        complaints.save(c);
        audit.record(actor, "complaint_closed", "complaints", c.getId(), Map.of());
        return detail(c);
    }

    /** How many complaints are past their reply-by date, for the waiting board. */
    @Transactional(readOnly = true)
    public int overdueCount() {
        return (int) complaints.findByInsurerIdAndStatusInOrderByReplyByAsc(InsurerContext.require(), OPEN).stream().filter(Complaints::overdue).count();
    }

    // ---- views ----

    private ClientView clientView(Complaint c) {
        boolean answered = "answered".equals(c.getStatus()) || "closed".equals(c.getStatus());
        String claimNo = c.getClaimId() == null ? null : claims.number(c.getClaimId()).orElse(null);
        return new ClientView(c.getId(), ref(c), c.getBody(), c.getStatus(), stage(c.getStatus()), c.getReplyBy(),
                answered ? c.getResponse() : null, answered ? c.getRespondedAt() : null, claimNo, IRA_NOTE, c.getCreatedAt());
    }

    private Detail detail(Complaint c) {
        ClientDirectory.Person p = clients.find(c.getClientId()).orElse(null);
        StaffDirectory.Person by = c.getHandledById() == null ? null : staff.find(c.getHandledById()).orElse(null);
        boolean open = OPEN.contains(c.getStatus());
        return new Detail(c.getId(), ref(c), p == null ? "Client" : p.fullName(), p == null ? null : p.phone(), c.getBody(),
                c.getStatus(), c.getReplyBy(), dueSoon(c), overdue(c), c.getResponse(), by == null ? null : by.name(),
                c.getEscalatedTo(), c.getEscalatedAt(), c.getRespondedAt(), c.getClaimId(), c.getCreatedAt(), open,
                "open".equals(c.getStatus()), "answered".equals(c.getStatus()));
    }

    static String stage(String status) {
        return switch (status) {
            case "open" -> "We are looking at it";
            case "escalated" -> "With a senior officer";
            case "answered" -> "Answered";
            default -> "Closed";
        };
    }

    static String ref(Complaint c) {
        return "CMP-" + c.getId().toString().substring(0, 6).toUpperCase();
    }

    static boolean overdue(Complaint c) {
        return OPEN.contains(c.getStatus()) && LocalDate.now(KAMPALA).isAfter(c.getReplyBy());
    }

    static boolean dueSoon(Complaint c) {
        return OPEN.contains(c.getStatus()) && !overdue(c) && !LocalDate.now(KAMPALA).plusDays(DUE_SOON_DAYS).isBefore(c.getReplyBy());
    }

    private static String preview(String body) {
        return body.length() <= 90 ? body : body.substring(0, 87) + "...";
    }

    private String name(Complaint c) {
        return clients.find(c.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client");
    }

    private Complaint find(UUID id) {
        return complaints.findByIdAndInsurerId(id, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("complaint_not_found", "No such complaint"));
    }

    private Complaint own(UUID clientId, UUID id) {
        return complaints.findByIdAndInsurerId(id, InsurerContext.require()).filter(c -> c.getClientId().equals(clientId))
                .orElseThrow(() -> ApiException.notFound("complaint_not_found", "No such complaint"));
    }
}
