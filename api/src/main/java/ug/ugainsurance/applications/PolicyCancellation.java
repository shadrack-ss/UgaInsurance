package ug.ugainsurance.applications;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.accounts.ClientDirectory;
import ug.ugainsurance.applications.domain.Policy;
import ug.ugainsurance.applications.infrastructure.PolicyRepository;
import ug.ugainsurance.notifications.Notices;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.ApprovalHandler;
import ug.ugainsurance.staff.ApprovalRequest;
import ug.ugainsurance.staff.Approvals;

/**
 * Policies behind on payment, and cancelling one (FR-M-06). A policy is never cancelled by one
 * person: finance or an administrator asks, and a different one of them agrees in Approvals
 * (SDD 2.6). The client is told once it is cancelled.
 */
@Service
@Transactional
public class PolicyCancellation implements ApprovalHandler {

    public static final String ACTION = "policy_cancel";

    /** A policy that missed an instalment, for the finance view. */
    public record Behind(UUID id, String number, String productTitle, String client, String status, LocalDate graceUntil,
                         java.time.OffsetDateTime pausedAt, boolean cancelRequested) {
    }

    /** One policy in the staff list by state (FR-S-15). */
    public record InState(UUID id, String number, String productTitle, String client, String status,
                          java.time.OffsetDateTime since) {
    }

    private final PolicyRepository policies;
    private final Policies lifecycle;
    private final Approvals approvals;
    private final ClientDirectory clients;
    private final Notices notices;
    private final ug.ugainsurance.content.PublishedContent content;

    PolicyCancellation(PolicyRepository policies, Policies lifecycle, @org.springframework.context.annotation.Lazy Approvals approvals,
                       ClientDirectory clients, Notices notices, ug.ugainsurance.content.PublishedContent content) {
        this.policies = policies;
        this.lifecycle = lifecycle;
        this.approvals = approvals;
        this.clients = clients;
        this.notices = notices;
        this.content = content;
    }

    @Transactional(readOnly = true)
    public List<Behind> behind(Actor actor) {
        Roles.require(actor, Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR);
        Set<UUID> asked = approvals.askedBy(actor).stream().filter(a -> ACTION.equals(a.action()) && "pending".equals(a.status()))
                .map(ApprovalRequest::entityId).collect(java.util.stream.Collectors.toSet());
        return policies.findByInsurerIdAndStatusInOrderByUpdatedAtAsc(InsurerContext.require(), Set.of("grace_period", "paused")).stream()
                .map(p -> new Behind(p.getId(), p.getNumber(), content.terms(p.getProductId()).map(t -> t.title()).orElse("Cover"),
                        clients.find(p.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client"), p.getStatus(),
                        p.getGraceUntil(), p.getPausedAt(), asked.contains(p.getId()))).toList();
    }

    /**
     * Policies in one state, oldest change first, so a person can see what has been waiting (FR-S-15). Any staff role
     * that handles policies may look; clients' names are shown, nothing more.
     */
    @Transactional(readOnly = true)
    public List<InState> inState(Actor actor, String status) {
        Roles.require(actor, Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR, Roles.UNDERWRITER, Roles.CLAIMS_MANAGER, Roles.COMPLIANCE_OFFICER);
        if (!java.util.Set.of("awaiting_payment", "active", "grace_period", "paused", "cancelled", "expired").contains(status)) {
            throw ApiException.badRequest("invalid_state", "Unknown policy state", "status");
        }
        return policies.findByInsurerIdAndStatusInOrderByUpdatedAtAsc(InsurerContext.require(), Set.of(status)).stream()
                .limit(200)
                .map(p -> new InState(p.getId(), p.getNumber(), content.terms(p.getProductId()).map(t -> t.title()).orElse("Cover"),
                        clients.find(p.getClientId()).map(ClientDirectory.Person::fullName).orElse("Client"), p.getStatus(), p.getUpdatedAt()))
                .toList();
    }

    public void request(Actor actor, UUID policyId, String reason) {
        Roles.require(actor, Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR);
        Policy p = policies.findByIdAndInsurerId(policyId, InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
        if (!Set.of("grace_period", "paused").contains(p.getStatus())) {
            throw ApiException.conflict("not_behind", "Only a policy behind on payment can be cancelled this way");
        }
        approvals.request(actor, ACTION, "policies", p.getId(), null, reason);
    }

    @Override
    public String action() {
        return ACTION;
    }

    @Override
    public Set<String> approverRoles() {
        return Set.of(Roles.FINANCE_OFFICER, Roles.ADMINISTRATOR);
    }

    @Override
    public String whyItNeedsASecondPerson() {
        return "Ending a client's cover is agreed by a second person";
    }

    @Override
    public String title(ApprovalRequest request) {
        return policies.findById(request.entityId()).map(p -> "Cancel policy " + p.getNumber()).orElse("Cancel a policy");
    }

    @Override
    public void approved(ApprovalRequest request, Actor approver) {
        Policy p = policies.findByIdAndInsurerId(request.entityId(), InsurerContext.require())
                .orElseThrow(() -> ApiException.notFound("policy_not_found", "No such policy"));
        if (!Set.of("grace_period", "paused").contains(p.getStatus())) {
            throw ApiException.conflict("not_behind", "This policy is no longer behind on payment");
        }
        lifecycle.cancel(p.getId(), request.requestReason(), approver);
        clients.find(p.getClientId()).ifPresent(c -> notices.tell(c.id(), c.phone(), "policy_cancelled",
                "UgaInsurance: your policy " + p.getNumber() + " has been cancelled because instalments were not paid. Open the app for details.",
                "Your policy " + p.getNumber() + " has been cancelled because instalments were not paid."));
    }

    @Override
    public void rejected(ApprovalRequest request, Actor approver) {
        // Nothing changes: the policy stays as it was
    }
}
