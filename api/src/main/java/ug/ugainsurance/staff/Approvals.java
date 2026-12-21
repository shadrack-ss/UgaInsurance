package ug.ugainsurance.staff;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.domain.Approval;
import ug.ugainsurance.staff.domain.StaffUser;
import ug.ugainsurance.staff.infrastructure.ApprovalRepository;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Second-person approval (SDD 3.7.5 ii, v): one person asks, a different person with the right
 * role and a high enough limit agrees or refuses. Declines, approvals above a limit,
 * cancellations, refunds, role, limit and permission changes all go through here; each kind is
 * an {@link ApprovalHandler} supplied by the module that owns the record.
 */
@Service
public class Approvals {

    private final ApprovalRepository approvals;
    private final StaffUserRepository staff;
    private final AuditLog audit;
    private final Map<String, ApprovalHandler> handlers;

    public Approvals(ApprovalRepository approvals, StaffUserRepository staff, AuditLog audit, List<ApprovalHandler> handlers) {
        this.approvals = approvals;
        this.staff = staff;
        this.audit = audit;
        this.handlers = handlers.stream().collect(Collectors.toMap(ApprovalHandler::action, Function.identity()));
    }

    @Transactional
    public ApprovalRequest request(Actor requester, String action, String entity, UUID entityId, Long amountUgx, String reason) {
        return request(requester, action, entity, entityId, amountUgx, reason, null);
    }

    /** As above, carrying what is to change (the new role, the permission to grant): the second person sees and approves exactly that. */
    @Transactional
    public ApprovalRequest request(Actor requester, String action, String entity, UUID entityId, Long amountUgx, String reason, String payload) {
        handler(action);
        if (reason == null || reason.isBlank() || reason.length() > 2000) {
            throw ApiException.badRequest("reason_required", "Say why this is needed (at most 2,000 characters)", "reason");
        }
        Approval a = new Approval();
        a.setInsurerId(InsurerContext.require());
        a.setAction(action);
        a.setEntity(entity);
        a.setEntityId(entityId);
        a.setAmountUgx(amountUgx);
        a.setPayload(payload);
        a.setRequestedBy(staffUser(requester));
        a.setRequestReason(reason.trim());
        try {
            approvals.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("approval_pending", "This is already waiting for a second person");
        }
        audit.record(requester, "approval_requested", entity, entityId, details(a));
        return view(a);
    }

    /** Pending requests on these records, for screens that show "change awaiting approval" beside a person. */
    @Transactional(readOnly = true)
    public List<ApprovalRequest> pendingOn(String entity, java.util.Collection<UUID> entityIds) {
        return approvals.findByInsurerIdAndStatusOrderByRequestedAtAsc(InsurerContext.require(), "pending").stream()
                .filter(a -> entity.equals(a.getEntity()) && entityIds.contains(a.getEntityId())).map(Approvals::view).toList();
    }

    @Transactional
    public ApprovalRequest approve(UUID id, Actor approver, String reason) {
        Approval a = pendingFor(id, approver);
        a.setStatus("approved");
        decide(a, approver, reason);
        handler(a.getAction()).approved(view(a), approver);
        audit.record(approver, "approval_approved", a.getEntity(), a.getEntityId(), details(a));
        return view(a);
    }

    @Transactional
    public ApprovalRequest reject(UUID id, Actor approver, String reason) {
        if (reason == null || reason.isBlank() || reason.length() > 2000) {
            throw ApiException.badRequest("reason_required", "Say why you are refusing, so the requester can fix it", "reason");
        }
        Approval a = pendingFor(id, approver);
        a.setStatus("rejected");
        decide(a, approver, reason);
        handler(a.getAction()).rejected(view(a), approver);
        audit.record(approver, "approval_rejected", a.getEntity(), a.getEntityId(), details(a));
        return view(a);
    }

    /** Pending requests this person may decide: not their own, their role, within their limit. */
    @Transactional(readOnly = true)
    public List<ApprovalRequest> waitingFor(Actor actor) {
        StaffUser me = staffUser(actor);
        return approvals.findByInsurerIdAndStatusOrderByRequestedAtAsc(InsurerContext.require(), "pending").stream()
                .filter(a -> !a.getRequestedBy().getId().equals(me.getId()))
                .filter(a -> handler(a.getAction()).approverRoles().contains(me.getRole()))
                .filter(a -> a.getAmountUgx() == null || !handler(a.getAction()).amountIsMoney() || a.getAmountUgx() <= me.getApprovalLimitUgx())
                .map(Approvals::view).toList();
    }

    @Transactional(readOnly = true)
    public List<ApprovalRequest> askedBy(Actor actor) {
        return approvals.findByInsurerIdAndRequestedByIdOrderByRequestedAtDesc(InsurerContext.require(), actor.id())
                .stream().map(Approvals::view).toList();
    }

    /**
     * Decided requests this person asked for or decided. Administrators and the claims manager,
     * who search the audit log (SDD 5.2.2), see every decision.
     */
    @Transactional(readOnly = true)
    public List<ApprovalRequest> decidedSince(Actor actor, OffsetDateTime since) {
        StaffUser me = staffUser(actor);
        boolean all = java.util.Set.of("administrator", "claims_manager").contains(me.getRole());
        return approvals.findByInsurerIdAndStatusNotAndDecidedAtAfterOrderByDecidedAtDesc(InsurerContext.require(), "pending", since)
                .stream().filter(a -> all || a.getRequestedBy().getId().equals(me.getId())
                        || (a.getApprovedBy() != null && a.getApprovedBy().getId().equals(me.getId())))
                .map(Approvals::view).toList();
    }

    public String detail(ApprovalRequest request) {
        return handler(request.action()).detail(request);
    }

    public String title(ApprovalRequest request) {
        return handler(request.action()).title(request);
    }

    public String whyItNeedsASecondPerson(String action) {
        return handler(action).whyItNeedsASecondPerson();
    }

    private Approval pendingFor(UUID id, Actor approver) {
        Approval a = approvals.findById(id).filter(x -> x.getInsurerId().equals(InsurerContext.require()))
                .orElseThrow(() -> ApiException.notFound("approval_not_found", "No such request"));
        if (!"pending".equals(a.getStatus())) {
            throw ApiException.conflict("already_decided", "Someone has already decided this");
        }
        StaffUser me = staffUser(approver);
        if (a.getRequestedBy().getId().equals(me.getId())) {
            throw ApiException.forbidden("own_request", "You cannot approve your own request");
        }
        if (!handler(a.getAction()).approverRoles().contains(me.getRole())) {
            throw ApiException.forbidden("not_your_approval", "Your role cannot decide this request");
        }
        if (a.getAmountUgx() != null && handler(a.getAction()).amountIsMoney() && a.getAmountUgx() > me.getApprovalLimitUgx()) {
            throw ApiException.forbidden("above_your_limit", "This amount is above your approval limit");
        }
        return a;
    }

    private void decide(Approval a, Actor approver, String reason) {
        a.setApprovedBy(staffUser(approver));
        if (reason != null && reason.length() > 2000) {
            throw ApiException.badRequest("reason_too_long", "Keep the reason to 2,000 characters", "reason");
        }
        a.setDecisionReason(reason == null || reason.isBlank() ? null : reason.trim());
        a.setDecidedAt(OffsetDateTime.now());
    }

    private ApprovalHandler handler(String action) {
        ApprovalHandler h = handlers.get(action);
        if (h == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_action", "Nothing handles approvals of type " + action);
        }
        return h;
    }

    private StaffUser staffUser(Actor actor) {
        if (actor == null || !"staff".equals(actor.type())) {
            throw ApiException.forbidden("staff_only", "Only staff can do this");
        }
        return staff.findById(actor.id()).orElseThrow(() -> ApiException.forbidden("no_access", "Not a staff member"));
    }

    private static Map<String, Object> details(Approval a) {
        Map<String, Object> d = new HashMap<>();
        d.put("approvalId", a.getId() == null ? null : a.getId().toString());
        d.put("action", a.getAction());
        d.put("status", a.getStatus());
        if (a.getAmountUgx() != null) {
            d.put("amountUgx", a.getAmountUgx());
        }
        return d;
    }

    static ApprovalRequest view(Approval a) {
        return new ApprovalRequest(a.getId(), a.getAction(), a.getEntity(), a.getEntityId(), a.getAmountUgx(),
                a.getRequestedBy().getId(), a.getRequestReason(), a.getStatus(),
                a.getApprovedBy() == null ? null : a.getApprovedBy().getId(), a.getDecisionReason(),
                a.getRequestedAt(), a.getDecidedAt(), a.getPayload());
    }
}
