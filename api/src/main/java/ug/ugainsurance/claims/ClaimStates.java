package ug.ugainsurance.claims;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.domain.ClaimEvent;
import ug.ugainsurance.claims.infrastructure.ClaimEventRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.web.ApiException;

/**
 * The claim's states and the only moves between them (SDD 3.2.4). The ninth state, Draft, lives
 * only on the phone until the claim is sent (Day 8). Every move writes a claim event and an audit
 * entry, and sets the target for the new stage. The target clock stops while the client has been
 * asked for documents and the waiting time is added back when they reply (FR-C-10).
 */
@Component
class ClaimStates {

    /**
     * The state names are what {@code claims.status} holds. The check on that column (V6) lists the same eight, so a
     * misspelling here is refused by the database.
     */
    static final String REPORTED = "reported";
    static final String DOCUMENTS_REQUESTED = "documents_requested";
    static final String UNDER_ASSESSMENT = "under_assessment";
    static final String DECLINE_AWAITING = "decline_awaiting_approval";
    static final String APPROVED = "approved";
    static final String DECLINED = "declined";
    static final String PAID = "paid";
    static final String CLOSED = "closed";

    /** With the insurer: shown in the claims queue. */
    static final Set<String> OPEN = Set.of(REPORTED, DOCUMENTS_REQUESTED, UNDER_ASSESSMENT, DECLINE_AWAITING, APPROVED);

    /** Documents and messages can still be added while the claim is being worked on. */
    static final Set<String> CLIENT_CAN_ADD = Set.of(REPORTED, DOCUMENTS_REQUESTED, UNDER_ASSESSMENT);

    private static final Map<String, Set<String>> MOVES = Map.of(
            REPORTED, Set.of(DOCUMENTS_REQUESTED, UNDER_ASSESSMENT),
            DOCUMENTS_REQUESTED, Set.of(UNDER_ASSESSMENT),
            UNDER_ASSESSMENT, Set.of(DOCUMENTS_REQUESTED, DECLINE_AWAITING, APPROVED),
            DECLINE_AWAITING, Set.of(DECLINED, UNDER_ASSESSMENT),
            APPROVED, Set.of(PAID, CLOSED),
            // A review asked for within 30 days reopens a declined claim (FR-C-12, Day 8)
            DECLINED, Set.of(CLOSED, UNDER_ASSESSMENT),
            PAID, Set.of(CLOSED),
            CLOSED, Set.of());

    /** Days the insurer aims to spend in each stage (FR-S-03); a placeholder until the insurer sets them. */
    private static final Map<String, Integer> TARGET_DAYS = Map.of(
            REPORTED, 2, UNDER_ASSESSMENT, 10, DECLINE_AWAITING, 3, APPROVED, 5);

    private final ClaimEventRepository events;
    private final AuditLog audit;

    ClaimStates(ClaimEventRepository events, AuditLog audit) {
        this.events = events;
        this.audit = audit;
    }

    static boolean allowed(String from, String to) {
        return MOVES.getOrDefault(from, Set.of()).contains(to);
    }

    /** Records the first state of a new claim. */
    void record(Claim c, Actor actor, String action) {
        events.save(event(c, null, c.getStatus(), actor, null));
        audit.record(actor, action, "claims", c.getId(), Map.of("to", c.getStatus()));
    }

    /** Moves the claim, or refuses with 409 when the move is not in the table. */
    void move(Claim c, String to, Actor actor, String action, String reason) {
        String from = c.getStatus();
        if (!allowed(from, to)) {
            throw ApiException.conflict("invalid_state", "This claim is " + from.replace('_', ' ')
                    + " and cannot be " + to.replace('_', ' ') + " now");
        }
        OffsetDateTime now = OffsetDateTime.now();
        if (DOCUMENTS_REQUESTED.equals(from)) {
            long paused = c.getDocsRequestedAt() == null ? 0 : Math.max(0, Duration.between(c.getDocsRequestedAt(), now).getSeconds());
            c.setClockPausedSeconds(c.getClockPausedSeconds() + paused);
            if (c.getTargetDueAt() != null) {
                c.setTargetDueAt(c.getTargetDueAt().plusSeconds(paused));
            }
        } else if (!DOCUMENTS_REQUESTED.equals(to)) {
            Integer days = TARGET_DAYS.get(to);
            c.setTargetDueAt(days == null ? null : now.plusDays(days));
        }
        c.setStatus(to);
        c.setStageEnteredAt(now);
        c.setUpdatedAt(now);
        events.save(event(c, from, to, actor, reason));
        audit.record(actor, action, "claims", c.getId(), Map.of("from", from, "to", to));
    }

    private static ClaimEvent event(Claim c, String from, String to, Actor actor, String reason) {
        ClaimEvent e = new ClaimEvent();
        e.setInsurerId(c.getInsurerId());
        e.setClaim(c);
        e.setFromStatus(from);
        e.setToStatus(to);
        e.setActorType(actor.type());
        e.setActorClientId("client".equals(actor.type()) ? actor.id() : null);
        e.setActorStaffId("staff".equals(actor.type()) ? actor.id() : null);
        e.setReason(reason);
        return e;
    }
}
