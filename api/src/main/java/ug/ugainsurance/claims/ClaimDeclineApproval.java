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
 * A proposed decline waits for a second officer (FR-C-11). Agreed: the claim is declined and only
 * now is the client told. Not agreed: it goes back to assessment. A decline of a claim with health
 * details can be agreed only by an officer with the health-data permission (FR-S-18).
 */
@Component
class ClaimDeclineApproval implements ApprovalHandler {

    static final String ACTION = "claim_decline";

    private final ClaimRepository claims;
    private final ClaimOutcomes outcomes;
    private final HealthDataAccess health;

    ClaimDeclineApproval(ClaimRepository claims, ClaimOutcomes outcomes, HealthDataAccess health) {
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
        return Set.of(Roles.CLAIMS_OFFICER, Roles.CLAIMS_MANAGER);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "A decline is checked by a second claims officer before the client is told";
    }

    @Override
    public String title(ApprovalRequest request) {
        return claims.findById(request.entityId()).map(c -> "Decline claim " + c.getClaimNo()).orElse("Decline a claim");
    }

    @Override
    public String detail(ApprovalRequest request) {
        return claims.findById(request.entityId())
                .map(c -> Boolean.TRUE.equals(c.getHasHealth()) ? "This claim has health details. Open the claim to read the reason."
                        : "Clause: " + c.getDecisionClause() + " · Reason: " + c.getDecisionReason())
                .orElse(null);
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        Claim c = waiting(request);
        if (Boolean.TRUE.equals(c.getHasHealth()) && !health.canSee(approver)) {
            throw ApiException.forbidden("health_permission_required",
                    "This claim has health details; only an officer with the health-data permission can agree to its decline");
        }
        outcomes.decline(c, approver);
        claims.save(c);
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        Claim c = waiting(request);
        outcomes.declineNotAgreed(c, approver, request.decisionReason());
        claims.save(c);
    }

    private Claim waiting(ApprovalRequest request) {
        Claim c = claims.findByIdAndInsurerId(request.entityId(), InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("claim_not_found", "No such claim"));
        if (!ClaimStates.DECLINE_AWAITING.equals(c.getStatus())) {
            throw ApiException.conflict("invalid_state", "This claim is no longer waiting for a decision on its decline");
        }
        return c;
    }
}
