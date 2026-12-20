package ug.ugainsurance.claims;

import java.time.OffsetDateTime;
import org.springframework.stereotype.Component;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;

/**
 * What happens to a claim once a decision stands, whether the officer made it alone or a second
 * person agreed to it. Kept apart from the desk so the approval handlers can use it.
 */
@Component
class ClaimOutcomes {

    private final ClaimStates states;
    private final ClientDirectory clients;
    private final Notices notices;

    ClaimOutcomes(ClaimStates states, ClientDirectory clients, Notices notices) {
        this.states = states;
        this.clients = clients;
        this.notices = notices;
    }

    /** Approves the claim at these figures. The caller has already checked who may (FR-C-11). */
    void approve(Claim c, long loss, long excess, long payout, Actor actor) {
        c.setAssessedLossUgx(loss);
        c.setExcessAppliedUgx(excess);
        c.setAmountApprovedUgx(payout);
        c.setPendingLossUgx(null);
        c.setPendingExcessUgx(null);
        c.setPayoutApprovalId(null);
        c.setDecidedAt(OffsetDateTime.now());
        states.move(c, ClaimStates.APPROVED, actor, "claim_approved", null);
        tell(c, "claim_approved", "UgaInsurance: there is a decision on claim " + c.getClaimNo() + ". Open the app to read it.",
                "There is a decision on your claim " + c.getClaimNo() + ". Open it to see the details.");
    }

    /** The decline stands: the client is told now and not before (FR-C-11). */
    void decline(Claim c, Actor approver) {
        c.setDecidedAt(OffsetDateTime.now());
        states.move(c, ClaimStates.DECLINED, approver, "claim_decline_agreed", null);
        tell(c, "claim_declined", "UgaInsurance: there is a decision on claim " + c.getClaimNo() + ". Open the app to read it.",
                "There is a decision on your claim " + c.getClaimNo() + ". Read why, and what you can do.");
    }

    /** The second officer did not agree: the claim goes back to assessment. */
    void declineNotAgreed(Claim c, Actor approver, String why) {
        c.setDecisionClause(null);
        c.setDecisionReason(null);
        c.setDeclineProposedById(null);
        c.setDeclineApprovalId(null);
        states.move(c, ClaimStates.UNDER_ASSESSMENT, approver, "claim_decline_not_agreed", why);
    }

    private void tell(Claim c, String template, String sms, String inApp) {
        clients.find(c.getClientId()).ifPresent(p -> notices.tell(p.id(), p.phone(), template, sms, inApp));
    }
}
