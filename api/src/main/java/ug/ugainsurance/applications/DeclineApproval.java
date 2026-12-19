package ug.ugainsurance.applications;

import java.time.OffsetDateTime;
import java.util.Set;
import org.springframework.stereotype.Component;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.domain.Application;
import ug.ugainsurance.applications.infrastructure.ApplicationRepository;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.ApprovalHandler;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.HealthDataAccess;

/**
 * A proposed decline waits for a second underwriter (FR-P-13). Agreed: the application is
 * declined and only now is the client told. Not agreed: it goes back to the underwriter's
 * queue. A decline of a health application can be agreed only by a permitted underwriter (FR-S-18).
 */
@Component
class DeclineApproval implements ApprovalHandler {

    static final String ACTION = "application_decline";

    private final ApplicationRepository applications;
    private final ApplicationStates states;
    private final HealthDataAccess health;
    private final ClientDirectory clients;
    private final Notices notices;

    DeclineApproval(ApplicationRepository applications, ApplicationStates states, HealthDataAccess health,
                    ClientDirectory clients, Notices notices) {
        this.applications = applications;
        this.states = states;
        this.health = health;
        this.clients = clients;
        this.notices = notices;
    }

    @Override
    public String action() {
        return ACTION;
    }

    @Override
    public Set<String> approverRoles() {
        return Set.of(Roles.UNDERWRITER);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "A decline is checked by a second underwriter before the client is told";
    }

    @Override
    public String title(ApprovalRequest request) {
        return applications.findById(request.entityId()).map(a -> "Decline application " + a.getNumber()).orElse("Decline an application");
    }

    @Override
    public String detail(ApprovalRequest request) {
        return applications.findById(request.entityId())
                .map(a -> "Reason: " + a.getDecisionReason() + " · Guideline: " + a.getDeclineGuideline())
                .orElse(null);
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        Application a = waiting(request);
        if (Boolean.TRUE.equals(a.getHasHealth()) && !health.canSee(approver)) {
            throw ApiException.forbidden("health_permission_required",
                    "This application has health answers; only an underwriter with the health-data permission can agree to its decline");
        }
        OffsetDateTime now = OffsetDateTime.now();
        a.setDecidedAt(now);
        a.setUpdatedAt(now);
        states.move(a, ApplicationStates.DECLINED, approver, "decline_agreed", null);
        applications.save(a);
        clients.find(a.getClientId()).ifPresent(c -> notices.tell(c.id(), c.phone(), "application_declined",
                "UgaInsurance: there is a decision on application " + a.getNumber() + ". Open the app to read it.",
                "There is a decision on your application. Read why, and what you can do."));
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        Application a = waiting(request);
        a.setDecisionReason(null);
        a.setDeclineGuideline(null);
        a.setReapplyAfter(null);
        a.setUpdatedAt(OffsetDateTime.now());
        states.move(a, ApplicationStates.SUBMITTED, approver, "decline_not_agreed", request.decisionReason());
        applications.save(a);
    }

    private Application waiting(ApprovalRequest request) {
        Application a = applications.findByIdAndInsurerId(request.entityId(), InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("application_not_found", "No such application"));
        if (!ApplicationStates.DECLINE_AWAITING.equals(a.getStatus())) {
            throw ApiException.conflict("invalid_state", "This application is no longer waiting for a decision on its decline");
        }
        return a;
    }
}
