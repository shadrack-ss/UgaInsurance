package ug.ugainsurance.claims;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.infrastructure.ClaimRepository;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;

/**
 * The two jobs that keep claims moving after they are reported (Day 8, SDD 3.2.4).
 *
 * <p><b>Overdue.</b> A claim past its stage target is flagged once, so the waiting board can show it and
 * the officer is asked for a written reason the client will read (FR-C-05). It is flagged once and not every
 * hour because the flag is a fact about the claim, not a reminder; the officer's reason clears nothing.
 *
 * <p><b>Auto-close.</b> A declined claim nobody asked to review closes 30 days after the decision, and a paid
 * claim 30 days after payment (FR-C-12). Closing ends the client's chance to add files, and the review
 * window is the same 30 days, so a claim is never closed while the client may still ask for a review.
 */
@Component
class ClaimFollowUp {

    /** Matches {@link ClientClaims#REVIEW_WINDOW_DAYS}: close exactly when the review window ends. */
    static final int AUTO_CLOSE_DAYS = ClientClaims.REVIEW_WINDOW_DAYS;

    private final ClaimRepository claims;
    private final ClaimStates states;
    private final AuditLog audit;
    private final ClientDirectory clients;
    private final Notices notices;

    ClaimFollowUp(ClaimRepository claims, ClaimStates states, AuditLog audit, ClientDirectory clients, Notices notices) {
        this.claims = claims;
        this.states = states;
        this.audit = audit;
        this.clients = clients;
        this.notices = notices;
    }

    /** Flags open claims whose stage target has passed. The target clock is stopped while documents are asked for. */
    @Transactional
    public int flagOverdue() {
        OffsetDateTime now = OffsetDateTime.now();
        int n = 0;
        for (Claim c : claims.findByStatusInAndOverdueFlaggedAtIsNull(ClaimStates.OPEN)) {
            if (c.getTargetDueAt() == null || ClaimStates.DOCUMENTS_REQUESTED.equals(c.getStatus())
                    || !now.isAfter(c.getTargetDueAt())) {
                continue;
            }
            InsurerContext.callAs(c.getInsurerId(), () -> {
                c.setOverdueFlaggedAt(now);
                audit.record(Actor.SYSTEM, "claim_overdue_flagged", "claims", c.getId(), Map.of("status", c.getStatus()));
                return claims.save(c);
            });
            n++;
        }
        return n;
    }

    /** Closes declined claims with no review request, and paid claims, 30 days on. */
    @Transactional
    public int closeOld() {
        OffsetDateTime before = OffsetDateTime.now().minusDays(AUTO_CLOSE_DAYS);
        List<Claim> due = new java.util.ArrayList<>(
                claims.findByStatusAndDecidedAtBeforeAndReviewRequestedAtIsNull(ClaimStates.DECLINED, before));
        due.addAll(claims.findByStatusAndPaidAtBefore(ClaimStates.PAID, before));
        for (Claim c : due) {
            InsurerContext.callAs(c.getInsurerId(), () -> {
                c.setClosedAt(OffsetDateTime.now());
                states.move(c, ClaimStates.CLOSED, Actor.SYSTEM, "claim_auto_closed", null);
                clients.find(c.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), "claim_closed",
                        "UgaInsurance: claim " + c.getClaimNo() + " is now closed.",
                        "Claim " + c.getClaimNo() + " is now closed. You can still read it in your claims list."));
                return claims.save(c);
            });
        }
        return due.size();
    }

    @Component
    @ConditionalOnProperty(name = "ugainsurance.jobs.enabled", havingValue = "true", matchIfMissing = true)
    static class Job {

        private final ClaimFollowUp followUp;

        Job(ClaimFollowUp followUp) {
            this.followUp = followUp;
        }

        /** Hourly is enough: targets are counted in days. */
        @Scheduled(cron = "0 10 * * * *", zone = "Africa/Kampala")
        @SchedulerLock(name = "claims-overdue", lockAtMostFor = "PT10M")
        void overdue() {
            followUp.flagOverdue();
        }

        /** Once a day, early, so a client is not told something is closed at night. */
        @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Kampala")
        @SchedulerLock(name = "claims-auto-close", lockAtMostFor = "PT30M")
        void autoClose() {
            followUp.closeOld();
        }
    }
}
