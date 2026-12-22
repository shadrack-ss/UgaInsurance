package ug.ugainsurance.applications;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.ApplicationViews.Answer;
import ug.ugainsurance.applications.ApplicationViews.Applicant;
import ug.ugainsurance.applications.ApplicationViews.DeclineInput;
import ug.ugainsurance.applications.ApplicationViews.Event;
import ug.ugainsurance.applications.ApplicationViews.FrequencyOption;
import ug.ugainsurance.applications.ApplicationViews.InfoInput;
import ug.ugainsurance.applications.ApplicationViews.PendingDecline;
import ug.ugainsurance.applications.ApplicationViews.QueueRow;
import ug.ugainsurance.applications.ApplicationViews.QuoteInput;
import ug.ugainsurance.applications.ApplicationViews.Renewal;
import ug.ugainsurance.applications.ApplicationViews.Reading;
import ug.ugainsurance.applications.ApplicationViews.StaffApplication;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ApplicationEvent;
import ug.ugainsurance.applications.domain.ProposalField;
import ug.ugainsurance.applications.domain.Quote;
import ug.ugainsurance.applications.infrastructure.ApplicationEventRepository;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.applications.infrastructure.QuoteRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.content.PublishedContent;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.Approvals;
import ug.ugainsurance.staff.HealthDataAccess;
import ug.ugainsurance.staff.StaffDirectory;

/**
 * The underwriter's side (FR-S-01, UC-06): the queue, an application's review, asking for more
 * information (FR-P-12), issuing a quote (FR-P-04) and proposing a decline that a second
 * underwriter must agree to (FR-P-13). Health answers and medical documents are shown only to
 * holders of the health-data permission; anyone else sees them hidden and cannot quote or
 * decline, though they can still ask for information (FR-S-18).
 */
@Service
@Transactional
public class Underwriting {

    /**
     * A quote is read on a phone before it is signed, so it is kept short like a card (60 words, NFR-U-01): at
     * most 20 lines of 300 characters in each list.
     */
    static final int MAX_TERMS = 20;
    static final int MAX_TERM_LENGTH = 300;

    private final ApplicationRepository applications;
    private final QuoteRepository quotes;
    private final ApplicationEventRepository events;
    private final ApplicationStates states;
    private final ApplicationParts parts;
    private final ProposalForms forms;
    private final PublishedContent content;
    private final ClientDirectory clients;
    private final StaffDirectory staff;
    private final HealthDataAccess health;
    private final Approvals approvals;
    private final Notices notices;
    private final AuditLog audit;
    private final ug.ugainsurance.learn.Reading reading;

    Underwriting(ApplicationRepository applications, QuoteRepository quotes, ApplicationEventRepository events,
                 ApplicationStates states, ApplicationParts parts, ProposalForms forms, PublishedContent content,
                 ClientDirectory clients, StaffDirectory staff, HealthDataAccess health, Approvals approvals,
                 Notices notices, AuditLog audit, ug.ugainsurance.learn.Reading reading) {
        this.applications = applications;
        this.quotes = quotes;
        this.events = events;
        this.states = states;
        this.parts = parts;
        this.forms = forms;
        this.content = content;
        this.clients = clients;
        this.staff = staff;
        this.health = health;
        this.approvals = approvals;
        this.notices = notices;
        this.audit = audit;
        this.reading = reading;
    }

    /** Open applications oldest first; "declined" shows the last 30 days (Figma 21). */
    @Transactional(readOnly = true)
    public List<QueueRow> queue(Actor actor, String view) {
        Roles.require(actor, Roles.UNDERWRITER);
        UUID insurer = InsurerContext.require();
        boolean seesHealth = health.canSee(actor);
        List<Application> list = "declined".equals(view)
                ? applications.findByInsurerIdAndStatusAndDecidedAtAfterOrderByDecidedAtDesc(insurer, ApplicationStates.DECLINED,
                        OffsetDateTime.now().minusDays(30))
                : applications.findByInsurerIdAndStatusInOrderBySubmittedAtAsc(insurer, switch (view == null ? "open" : view) {
                    case "new" -> Set.of(ApplicationStates.SUBMITTED);
                    case "info" -> Set.of(ApplicationStates.INFO_REQUESTED);
                    case "quoted" -> Set.of(ApplicationStates.QUOTED);
                    case "mine", "open" -> ApplicationStates.WITH_INSURER;
                    default -> throw ApiException.badRequest("unknown_view", "Choose open, mine, new, info, quoted or declined", "view");
                });
        Map<UUID, StaffDirectory.Person> people = staff.findAll(list.stream().map(Application::getAssignedToId)
                .filter(java.util.Objects::nonNull).toList());
        List<QueueRow> out = new ArrayList<>();
        for (Application a : list) {
            boolean mine = actor.id().equals(a.getAssignedToId());
            if ("mine".equals(view) && !mine) {
                continue;
            }
            StaffDirectory.Person to = a.getAssignedToId() == null ? null : people.get(a.getAssignedToId());
            boolean h = Boolean.TRUE.equals(a.getHasHealth());
            out.add(new QueueRow(a.getId(), a.getNumber(), clientName(a), a.getRenewsPolicyId() == null ? productTitle(a) : productTitle(a) + " · renewal", reading(a), a.getStatus(),
                    staffStage(a.getStatus()), waiting(a), ApplicationStates.INFO_REQUESTED.equals(a.getStatus()),
                    a.getSubmittedAt(), to == null ? null : to.name(), mine, h, h && !seesHealth));
        }
        return out;
    }

    @Transactional
    public StaffApplication get(Actor actor, UUID id) {
        Roles.require(actor, Roles.UNDERWRITER);
        Application a = find(id);
        StaffApplication view = view(actor, a);
        if (view.health() && !view.healthHidden()) {
            audit.record(actor, "health_answers_viewed", "applications", a.getId(), Map.of());
        }
        return view;
    }

    /** Takes an unassigned application; a health application only with the permission. */
    public StaffApplication take(Actor actor, UUID id) {
        Roles.require(actor, Roles.UNDERWRITER);
        Application a = find(id);
        if (a.getAssignedToId() != null && !a.getAssignedToId().equals(actor.id())) {
            throw ApiException.conflict("already_assigned", "Another underwriter has this application");
        }
        if (Boolean.TRUE.equals(a.getHasHealth()) && !health.canSee(actor)) {
            throw ApiException.forbidden("health_permission_required",
                    "This application has health answers; only underwriters with the health-data permission can take it");
        }
        if (!ApplicationStates.WITH_INSURER.contains(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "This application is not open");
        }
        a.setAssignedToId(actor.id());
        audit.record(actor, "application_taken", "applications", a.getId(), Map.of());
        return view(actor, applications.save(a));
    }

    /** Asks the client for something; the waiting clock pauses until they reply (FR-P-12). */
    public StaffApplication requestInfo(Actor actor, UUID id, InfoInput in) {
        Roles.require(actor, Roles.UNDERWRITER);
        Application a = find(id);
        String note = in == null || in.note() == null ? "" : in.note().trim();
        if (note.length() < 10 || note.length() > 1000) {
            throw ApiException.badRequest("invalid_note", "Say what is needed and why, in 10 to 1,000 characters", "note");
        }
        int days = in.dueDays() == null ? 7 : in.dueDays();
        if (days < 1 || days > 30) {
            throw ApiException.badRequest("invalid_due", "Give the client 1 to 30 days", "dueDays");
        }
        OffsetDateTime now = OffsetDateTime.now();
        a.setInfoRequestNote(note);
        a.setInfoRequestedAt(now);
        a.setInfoDueAt(now.plusDays(days));
        a.setInfoReplyNote(null);
        a.setInfoRepliedAt(null);
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.INFO_REQUESTED, actor, "application_info_requested", null);
        applications.save(a);
        tell(a, "application_info_requested",
                "UgaInsurance: your insurer needs one more thing for application " + a.getNumber() + ". Open the app to see what.",
                "Your insurer needs one more thing for " + productTitle(a) + ". See what is needed and add it.");
        return view(actor, a);
    }

    /** Issues a quote; a new quote replaces an earlier one that was not signed (FR-P-04, FR-P-06). */
    public StaffApplication quote(Actor actor, UUID id, QuoteInput in) {
        Roles.require(actor, Roles.UNDERWRITER);
        Application a = find(id);
        mayDecide(actor, a);
        if (!Set.of(ApplicationStates.SUBMITTED, ApplicationStates.QUOTED).contains(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "A quote can be issued only on an application waiting for one");
        }
        if (in == null || in.premiumUgx() == null || in.premiumUgx() < 1000) {
            throw ApiException.badRequest("invalid_premium", "Enter the yearly premium in UGX", "premiumUgx");
        }
        if (in.sumInsuredUgx() == null || in.sumInsuredUgx() < 1000) {
            throw ApiException.badRequest("invalid_sum_insured", "Enter the sum insured in UGX", "sumInsuredUgx");
        }
        if (in.excessUgx() == null || in.excessUgx() < 0 || in.excessUgx() > in.sumInsuredUgx()) {
            throw ApiException.badRequest("invalid_excess", "The excess is from 0 up to the sum insured", "excessUgx");
        }
        String summary = in.insuredSummary() == null ? "" : in.insuredSummary().trim();
        if (summary.isEmpty() || summary.length() > 500) {
            throw ApiException.badRequest("invalid_summary", "Describe what is insured, in at most 500 characters", "insuredSummary");
        }
        Map<String, Object> terms = new LinkedHashMap<>();
        terms.put("benefits", list(in.benefits(), "benefits", true));
        terms.put("limits", list(in.limits(), "limits", false));
        terms.put("conditions", list(in.conditions(), "conditions", false));
        terms.put("exclusions", list(in.exclusions(), "exclusions", true));
        Renewal renewal = parts.renewal(a);
        String note = null;
        LocalDate today = LocalDate.now();
        LocalDate start;
        LocalDate validUntil;
        if (renewal == null) {
            start = in.coverStart() == null ? today : in.coverStart();
            if (start.isBefore(today) || start.isAfter(today.plusMonths(6))) {
                throw ApiException.badRequest("invalid_cover_start", "Cover starts today or within 6 months", "coverStart");
            }
            int valid = in.validDays() == null ? 30 : in.validDays();
            if (valid < 1 || valid > 60) {
                throw ApiException.badRequest("invalid_validity", "A quote is valid for 1 to 60 days", "validDays");
            }
            validUntil = today.plusDays(valid);
        } else {
            // The new year follows straight on from the old one, and the offer stands until that one ends
            boolean ended = renewal.endsOn().isBefore(today);
            start = ended ? today : renewal.endsOn().plusDays(1);
            validUntil = ended ? today.plusDays(14) : renewal.endsOn();
            note = in.renewalNote() == null ? "" : in.renewalNote().trim();
            if (note.length() > 500) {
                throw ApiException.badRequest("invalid_renewal_note", "Say what changed in at most 500 characters", "renewalNote");
            }
            if (terms.values().stream().flatMap(v -> ((List<?>) v).stream()).anyMatch(renewal.servedTerms()::contains)) {
                throw ApiException.badRequest("served_waiting_period",
                        "Leave out the waiting period lines: the client has already served that time", "exclusions");
            }
            // Dropping what has been served is not a change to explain
            Map<String, Object> carried = new LinkedHashMap<>();
            renewal.lastTerms().forEach((k, v) -> carried.put(k, ((List<?>) v).stream()
                    .filter(t -> !renewal.servedTerms().contains(t)).toList()));
            boolean changed = renewal.wordingChanged() || in.premiumUgx() != renewal.lastPremiumUgx()
                    || in.sumInsuredUgx() != renewal.lastSumInsuredUgx() || in.excessUgx() != renewal.lastExcessUgx()
                    || !terms.equals(carried);
            if (changed && note.isEmpty()) {
                throw ApiException.badRequest("renewal_note_required",
                        "Say in plain words why the price or the cover changed since last year", "renewalNote");
            }
            note = note.isEmpty() ? null : note;
        }
        PublishedContent.ProductTerms p = content.terms(a.getProductId()).orElseThrow();
        List<FrequencyOption> options = ApplicationParts.frequencies(in.premiumUgx(), p.paymentFrequencies());

        Quote q = new Quote();
        q.setInsurerId(a.getInsurerId());
        q.setApplication(a);
        q.setIssuedById(actor.id());
        q.setPremiumUgx(in.premiumUgx());
        q.setSumInsuredUgx(in.sumInsuredUgx());
        q.setExcessUgx(in.excessUgx());
        q.setInsuredSummary(summary);
        q.setTerms(terms);
        q.setFrequencyOptions(options.stream().map(o -> Map.<String, Object>of("frequency", o.frequency(),
                "instalment_ugx", o.instalmentUgx(), "payments", o.payments(), "total_ugx", o.totalUgx())).toList());
        q.setCoverStart(start);
        q.setValidUntil(validUntil);
        q.setRenewalNote(note);
        q = quotes.save(q);
        for (Quote old : quotes.findByApplicationIdOrderByCreatedAtDesc(a.getId())) {
            if (!old.getId().equals(q.getId()) && "issued".equals(old.getStatus())) {
                old.setStatus("superseded");
                old.setSupersededBy(q);
                quotes.save(old);
            }
        }
        OffsetDateTime now = OffsetDateTime.now();
        a.setDecidedAt(now);
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.QUOTED, actor, "quote_issued", null);
        applications.save(a);
        if (renewal == null) {
            tell(a, "quote_ready", "UgaInsurance: your quote for application " + a.getNumber() + " is ready. Open the app to see it.",
                    "Your quote for " + productTitle(a) + " is ready.");
        } else {
            tell(a, "renewal_offer", "UgaInsurance: your renewal offer for policy " + renewal.policyNumber() + " is ready. Your cover ends on "
                    + renewal.endsOn() + ". Open the app to see it.", "Your renewal offer for " + productTitle(a)
                    + " is ready. Your cover ends on " + renewal.endsOn() + ".");
        }
        return view(actor, a);
    }

    /** Proposes a decline; the client is told only once a second underwriter agrees (FR-P-13). */
    public StaffApplication proposeDecline(Actor actor, UUID id, DeclineInput in) {
        Roles.require(actor, Roles.UNDERWRITER);
        Application a = find(id);
        mayDecide(actor, a);
        String reason = in == null || in.reason() == null ? "" : in.reason().trim();
        if (reason.length() < 20 || reason.length() > 1000) {
            throw ApiException.badRequest("invalid_reason", "Give the reason in plain words the client will understand (20 to 1,000 characters)", "reason");
        }
        String guideline = in.guideline() == null ? "" : in.guideline().trim();
        if (guideline.isEmpty() || guideline.length() > 300) {
            throw ApiException.badRequest("invalid_guideline", "Name the underwriting guideline the decline relies on", "guideline");
        }
        if (in.reapplyAfter() != null && !in.reapplyAfter().isAfter(LocalDate.now())) {
            throw ApiException.badRequest("invalid_reapply", "The date to apply again must be in the future", "reapplyAfter");
        }
        a.setDecisionReason(reason);
        a.setDeclineGuideline(guideline);
        a.setReapplyAfter(in.reapplyAfter());
        a.setDeclineProposedById(actor.id());
        a.setUpdatedAt(OffsetDateTime.now());
        states.move(a, ApplicationStates.DECLINE_AWAITING, actor, "decline_proposed", null);
        applications.save(a);
        var request = approvals.request(actor, DeclineApproval.ACTION, "applications", a.getId(), null, reason);
        a.setDeclineApprovalId(request.id());
        applications.save(a);
        return view(actor, a);
    }

    // ---- views ----

    StaffApplication view(Actor actor, Application a) {
        boolean seesHealth = health.canSee(actor);
        boolean h = Boolean.TRUE.equals(a.getHasHealth());
        boolean hidden = h && !seesHealth;
        PublishedContent.ProductTerms p = content.terms(a.getProductId()).orElseThrow();
        ClientDirectory.Person c = clients.find(a.getClientId()).orElse(null);
        Map<String, Object> healthAnswers = hidden ? Map.of() : forms.healthAnswers(a);
        List<Answer> answers = new ArrayList<>();
        for (ProposalField f : forms.fields(a.getProductId())) {
            if ("photo".equals(f.getFieldType()) || "document".equals(f.getFieldType())) {
                continue;
            }
            boolean isHealth = Boolean.TRUE.equals(f.getIsHealth());
            Object value = isHealth ? healthAnswers.get(f.getFieldKey()) : a.getAnswers().get(f.getFieldKey());
            answers.add(new Answer(f.getFieldKey(), f.getLabel(), f.getFieldType(), Boolean.TRUE.equals(f.getIsMaterialFact()),
                    isHealth, isHealth && hidden ? null : value, isHealth && !seesHealth));
        }
        List<ApplicationViews.Document> docs = parts.documents(a.getId(), seesHealth);
        int hiddenDocs = seesHealth ? 0 : (int) parts.documentRows(a.getId()).stream().filter(d -> Boolean.TRUE.equals(d.getIsHealth())).count();
        boolean mine = actor.id().equals(a.getAssignedToId());
        boolean open = ApplicationStates.WITH_INSURER.contains(a.getStatus());
        boolean canDecide = mine && !hidden && Set.of(ApplicationStates.SUBMITTED, ApplicationStates.QUOTED).contains(a.getStatus());
        StaffDirectory.Person to = staff.find(a.getAssignedToId()).orElse(null);
        PendingDecline pending = null;
        if (ApplicationStates.DECLINE_AWAITING.equals(a.getStatus())) {
            StaffDirectory.Person by = staff.find(a.getDeclineProposedById()).orElse(null);
            pending = new PendingDecline(by == null ? null : by.name(), a.getDecisionReason(), a.getDeclineGuideline(),
                    a.getReapplyAfter(), a.getDeclineApprovalId(), actor.id().equals(a.getDeclineProposedById()));
        }
        List<ApplicationEvent> history = events.findByApplicationIdOrderByAtAsc(a.getId());
        Map<UUID, StaffDirectory.Person> names = staff.findAll(history.stream().map(ApplicationEvent::getActorStaffId)
                .filter(java.util.Objects::nonNull).toList());
        List<Event> eventViews = history.stream().map(e -> new Event(e.getFromStatus(), e.getToStatus(),
                "staff".equals(e.getActorType()) ? names.getOrDefault(e.getActorStaffId(), new StaffDirectory.Person(null, "Staff", null)).name()
                        : "client".equals(e.getActorType()) ? "Client" : "System",
                e.getNote(), e.getAt())).toList();
        return new StaffApplication(a.getId(), a.getNumber(), p.id(), p.title(), p.category(), a.getStatus(), staffStage(a.getStatus()),
                c == null ? null : new Applicant(c.fullName(), c.phone(), c.language(), c.maskedNationalId()),
                answers, docs, hiddenDocs, p.beneficiaries(), parts.beneficiaries(a.getId()), reading(a),
                ApplicationParts.infoRequest(a), parts.quotes(a.getId()), pending, ApplicationParts.decline(a), eventViews,
                h, hidden, to == null ? null : to.name(), mine,
                open && a.getAssignedToId() == null && (!h || seesHealth),
                canDecide, ApplicationStates.SUBMITTED.equals(a.getStatus()),
                ApplicationParts.frequencies(100_000, p.paymentFrequencies()), suggestedTerms(a),
                waiting(a), a.getSubmittedAt(), parts.renewal(a));
    }

    /** Terms taken from the cards the client read, for the underwriter to adjust (FR-P-04). */
    private Map<String, List<String>> suggestedTerms(Application a) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        out.put("benefits", new ArrayList<>());
        out.put("limits", new ArrayList<>());
        out.put("conditions", new ArrayList<>());
        out.put("exclusions", new ArrayList<>());
        if (a.getContentVersionId() == null) {
            return out;
        }
        content.readableVersion(a.getContentVersionId()).ifPresent(v -> {
            for (PublishedContent.ClientCard card : v.cards()) {
                String bucket = switch (card.type()) {
                    case "covered" -> "benefits";
                    case "limit" -> "limits";
                    case "not_covered" -> "exclusions";
                    case "waiting_period", "excess" -> "conditions";
                    default -> null;
                };
                if (bucket == null) {
                    continue;
                }
                if (card.points().isEmpty()) {
                    if (!card.body().isBlank()) {
                        out.get(bucket).add(card.body());
                    }
                } else {
                    for (Map<String, Object> pt : card.points()) {
                        Object label = pt.get("label");
                        Object text = pt.get("text");
                        out.get(bucket).add(label == null ? String.valueOf(text) : label + ": " + text);
                    }
                }
            }
        });
        return out;
    }

    private void mayDecide(Actor actor, Application a) {
        if (Boolean.TRUE.equals(a.getHasHealth()) && !health.canSee(actor)) {
            throw ApiException.forbidden("health_permission_required",
                    "This application has health answers; only an underwriter with the health-data permission can quote or decline it");
        }
        if (!actor.id().equals(a.getAssignedToId())) {
            throw ApiException.forbidden("not_assigned", "Take this application first: it is not assigned to you");
        }
    }

    private Application find(UUID id) {
        return applications.findByIdAndInsurerId(id, InsurerContext.require())
                .filter(a -> !ApplicationStates.DRAFT.equals(a.getStatus()))
                .orElseThrow(() -> ApiException.notFound("application_not_found", "No such application"));
    }

    private Reading reading(Application a) {
        if (a.getContentVersionId() == null) {
            return null;
        }
        try {
            var p = reading.progress(a.getClientId(), a.getContentVersionId());
            return new Reading(p.readPercent(), p.understood(), p.checks());
        } catch (ApiException e) {
            return null;
        }
    }

    /** Time with the insurer, without the time spent waiting for the client (FR-P-12, FR-S-03). */
    static long waiting(Application a) {
        if (a.getSubmittedAt() == null) {
            return 0;
        }
        OffsetDateTime end = Set.of(ApplicationStates.SUBMITTED, ApplicationStates.INFO_REQUESTED, ApplicationStates.VISIT_BOOKED,
                ApplicationStates.DECLINE_AWAITING).contains(a.getStatus()) || a.getDecidedAt() == null ? OffsetDateTime.now() : a.getDecidedAt();
        long seconds = Duration.between(a.getSubmittedAt(), end).getSeconds() - a.getClockPausedSeconds();
        if (ApplicationStates.INFO_REQUESTED.equals(a.getStatus()) && a.getInfoRequestedAt() != null) {
            seconds -= Duration.between(a.getInfoRequestedAt(), OffsetDateTime.now()).getSeconds();
        }
        return Math.max(0, seconds);
    }

    static String staffStage(String status) {
        return switch (status) {
            case "submitted" -> "New";
            case "info_requested" -> "Waiting for the client";
            case "visit_booked" -> "Waiting for originals";
            case "decline_awaiting_approval" -> "Decline awaiting approval";
            case "quoted" -> "Quote issued";
            case "declined" -> "Declined";
            default -> status.replace('_', ' ');
        };
    }

    private void tell(Application a, String template, String sms, String inApp) {
        clients.find(a.getClientId()).ifPresent(c -> notices.tell(c.id(), c.phone(), template, sms, inApp));
    }

    private String clientName(Application a) {
        return clients.find(a.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client");
    }

    private String productTitle(Application a) {
        return content.terms(a.getProductId()).map(PublishedContent.ProductTerms::title).orElse("Cover");
    }

    private static List<String> list(List<String> items, String field, boolean required) {
        List<String> out = new ArrayList<>();
        for (String s : items == null ? List.<String>of() : items) {
            if (s != null && !s.isBlank()) {
                if (s.trim().length() > MAX_TERM_LENGTH) {
                    throw ApiException.badRequest("term_too_long", "Each line can have at most " + MAX_TERM_LENGTH + " characters", field);
                }
                out.add(s.trim());
            }
        }
        if (required && out.isEmpty()) {
            throw ApiException.badRequest("terms_required", "List the " + field + " that apply to this quote", field);
        }
        if (out.size() > MAX_TERMS) {
            throw ApiException.badRequest("too_many_terms", "At most " + MAX_TERMS + " " + field, field);
        }
        return out;
    }
}
