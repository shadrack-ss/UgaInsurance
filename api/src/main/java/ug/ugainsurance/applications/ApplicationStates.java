package ug.ugainsurance.applications;

import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.domain.ApplicationEvent;
import ug.ugainsurance.applications.infrastructure.ApplicationEventRepository;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.web.ApiException;

/**
 * The 12 application states and the only moves between them (SDD 3.2.2). Any other move is
 * refused, and every move writes an application event and an audit entry (SDD 3.2).
 */
@Component
class ApplicationStates {

    /**
     * The state names are what {@code applications.status} holds, and the database check lists the same twelve.
     */
    static final String DRAFT = "draft";
    static final String SUBMITTED = "submitted";
    static final String INFO_REQUESTED = "info_requested";
    static final String VISIT_BOOKED = "visit_booked";
    static final String DECLINE_AWAITING = "decline_awaiting_approval";
    static final String DECLINED = "declined";
    static final String QUOTED = "quoted";
    static final String EXPIRED = "expired";
    static final String CONFIRMED = "confirmed";
    static final String SIGNED = "signed";
    static final String ACTIVE = "active";
    static final String WITHDRAWN = "withdrawn";

    /** Still being worked on: one per client and product (V13 ux_applications_open). */
    static final Set<String> OPEN = Set.of(DRAFT, SUBMITTED, INFO_REQUESTED, VISIT_BOOKED, DECLINE_AWAITING, QUOTED, CONFIRMED, SIGNED);

    /** With the insurer: shown in the underwriting queue. */
    static final Set<String> WITH_INSURER = Set.of(SUBMITTED, INFO_REQUESTED, VISIT_BOOKED, DECLINE_AWAITING, QUOTED);

    private static final Map<String, Set<String>> MOVES = Map.ofEntries(
            Map.entry(DRAFT, Set.of(SUBMITTED, WITHDRAWN)),
            Map.entry(SUBMITTED, Set.of(INFO_REQUESTED, VISIT_BOOKED, QUOTED, DECLINE_AWAITING, WITHDRAWN)),
            Map.entry(INFO_REQUESTED, Set.of(SUBMITTED, WITHDRAWN)),
            Map.entry(VISIT_BOOKED, Set.of(SUBMITTED, WITHDRAWN)),
            Map.entry(DECLINE_AWAITING, Set.of(DECLINED, SUBMITTED, WITHDRAWN)),
            // A changed offer is a new quote; the old one is kept and marked superseded (FR-P-06)
            Map.entry(QUOTED, Set.of(QUOTED, CONFIRMED, EXPIRED, WITHDRAWN)),
            // A confirmed quote that passes its date unsigned expires too
            Map.entry(CONFIRMED, Set.of(SIGNED, EXPIRED, WITHDRAWN)),
            Map.entry(SIGNED, Set.of(ACTIVE)),
            Map.entry(DECLINED, Set.of()),
            Map.entry(EXPIRED, Set.of()),
            Map.entry(WITHDRAWN, Set.of()),
            Map.entry(ACTIVE, Set.of()));

    private final ApplicationEventRepository events;
    private final AuditLog audit;

    ApplicationStates(ApplicationEventRepository events, AuditLog audit) {
        this.events = events;
        this.audit = audit;
    }

    static boolean allowed(String from, String to) {
        return MOVES.getOrDefault(from, Set.of()).contains(to);
    }

    /** Records the first state of a new application. */
    void record(Application a, String from, String to, Actor actor, String action) {
        events.save(new ApplicationEvent(a.getInsurerId(), a.getId(), from, to, actor.type(),
                "client".equals(actor.type()) ? actor.id() : null,
                "staff".equals(actor.type()) ? actor.id() : null, null));
        audit.record(actor, action, "applications", a.getId(), Map.of("to", to));
    }

    /** Moves the application, or refuses with 409 when the move is not in the table. */
    void move(Application a, String to, Actor actor, String action, String note) {
        String from = a.getStatus();
        if (!allowed(from, to)) {
            throw ApiException.conflict("invalid_state", "This application is " + from.replace('_', ' ')
                    + " and cannot be " + to.replace('_', ' ') + " now");
        }
        a.setStatus(to);
        events.save(new ApplicationEvent(a.getInsurerId(), a.getId(), from, to, actor.type(),
                "client".equals(actor.type()) ? actor.id() : null,
                "staff".equals(actor.type()) ? actor.id() : null, note));
        audit.record(actor, action, "applications", a.getId(), Map.of("from", from, "to", to));
    }
}
