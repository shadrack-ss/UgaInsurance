package ug.ugainsurance.claims;

import java.util.Set;
import org.springframework.stereotype.Component;
import ug.ugainsurance.claims.domain.Claim;
import ug.ugainsurance.claims.infrastructure.ClaimRepository;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.ApprovalHandler;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.HealthDataAccess;

/**
 * A payout above the officer's limit (FR-C-11). The claim stays under assessment until a claims
 * manager whose own limit covers the amount agrees; the approvals service checks that limit.
 * Not agreed: the officer's figures are cleared and the claim stays under assessment.
 */
@Component
class ClaimPayoutApproval implements ApprovalHandler {

    /**
     * The name must be one the {@code approval} table allows (V7). A new kind of approval needs a migration first.
     */
    static final String ACTION = "claim_approve_above_limit";

    private final ClaimRepository claims;
    private final ClaimOutcomes outcomes;
    private final HealthDataAccess health;

    ClaimPayoutApproval(ClaimRepository claims, ClaimOutcomes outcomes, HealthDataAccess health) {
        this.claims = claims;
        this.outcomes = outcomes;
        this.health = health;
    }

    @Override
    public String action() {
        return ACTION;
    }

    @Override
    public Set<String> approverRoles() {
        return Set.of(Roles.CLAIMS_MANAGER);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "A payout above an officer's limit is agreed by a claims manager";
    }

    @Override
    public String title(ApprovalRequest request) {
        return claims.findById(request.entityId()).map(c -> "Approve the payout on claim " + c.getClaimNo()).orElse("Approve a payout");
    }

    @Override
    public String detail(ApprovalRequest request) {
        return claims.findById(request.entityId()).map(c -> Boolean.TRUE.equals(c.getHasHealth())
                ? "This claim has health details. Open the claim to read the assessment."
                : "Loss UGX " + c.getPendingLossUgx() + " less excess UGX " + c.getPendingExcessUgx()
                        + " = payout UGX " + request.amountUgx()).orElse(null);
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        Claim c = waiting(request);
        if (Boolean.TRUE.equals(c.getHasHealth()) && !health.canSee(approver)) {
            throw ApiException.forbidden("health_permission_required",
                    "This claim has health details; only someone with the health-data permission can agree to its payout");
        }
        outcomes.approve(c, c.getPendingLossUgx(), c.getPendingExcessUgx(), c.getPendingLossUgx() - c.getPendingExcessUgx(), approver);
        claims.save(c);
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        Claim c = waiting(request);
        c.setPendingLossUgx(null);
        c.setPendingExcessUgx(null);
        c.setPayoutApprovalId(null);
        claims.save(c);
    }

    private Claim waiting(ApprovalRequest request) {
        Claim c = claims.findByIdAndInsurerId(request.entityId(), InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("claim_not_found", "No such claim"));
        if (!ClaimStates.UNDER_ASSESSMENT.equals(c.getStatus()) || c.getPendingLossUgx() == null) {
            throw ApiException.conflict("invalid_state", "This claim is no longer waiting for its payout to be agreed");
        }
        return c;
    }
}
