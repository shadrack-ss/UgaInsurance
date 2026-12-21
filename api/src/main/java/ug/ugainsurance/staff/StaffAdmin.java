package ug.ugainsurance.staff;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Lazy;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.shared.security.Roles;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.domain.StaffPermission;
import ug.ugainsurance.staff.domain.StaffUser;
import ug.ugainsurance.staff.infrastructure.ApprovalRepository;
import ug.ugainsurance.staff.infrastructure.StaffPermissionRepository;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

/**
 * Roles, approval limits and the health-data permission (FR-S-11, SDD 3.7.5). These are the changes that decide who
 * can see an illness or release money, so none of them takes effect on one person's say: an administrator asks, a
 * <b>second administrator</b> agrees, and only then is the change made (the shared approval service refuses the
 * same person twice). The asking and the agreeing are both in the audit log.
 *
 * <p>Limits are checked against the role's ceiling in {@code role_permission}, as data and not code: the insurer's
 * supervisors have not yet confirmed the figures. A role with no ceiling row can only have a limit of zero.
 * Changing a person's role away from underwriter or claims officer ends their health-data permission with it,
 * because those are the only two roles that may hold it.
 */
@Service
@Transactional
public class StaffAdmin {

    /** Only administrators run the team; the second one is a different administrator. */
    static final String[] ROLES = {Roles.ADMINISTRATOR};

    static final Set<String> ALL_ROLES = Set.of("underwriter", "claims_officer", "claims_manager", "content_editor",
            "compliance_officer", "finance_officer", "administrator");

    /** The {@code role_permission.permission} whose ceiling bounds a person's approval limit. */
    static final String LIMIT_PERMISSION = "approve_payout";

    public record Pending(UUID id, String action, String summary, UUID requestedBy) {
    }

    public record Member(UUID id, String name, String email, String role, long limitUgx, long ceilingUgx, boolean removed,
                         boolean health, boolean healthEligible, List<Pending> pending) {
    }

    private final StaffUserRepository staff;
    private final StaffPermissionRepository permissions;
    private final ApprovalRepository approvalRows;
    private final Approvals approvals;
    private final AuditLog audit;
    private final JdbcTemplate jdbc;

    StaffAdmin(StaffUserRepository staff, StaffPermissionRepository permissions, ApprovalRepository approvalRows,
               @Lazy Approvals approvals, AuditLog audit, JdbcTemplate jdbc) {
        this.staff = staff;
        this.permissions = permissions;
        this.approvalRows = approvalRows;
        this.approvals = approvals;
        this.audit = audit;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Member> team(Actor actor) {
        Roles.require(actor, ROLES);
        UUID insurer = InsurerContext.require();
        List<StaffUser> all = staff.findAll().stream().filter(s -> s.getInsurerId().equals(insurer))
                .sorted(java.util.Comparator.comparing(StaffUser::getSurname).thenComparing(StaffUser::getFirstName)).toList();
        Map<UUID, List<Pending>> pending = approvals.pendingOn("staff_users", all.stream().map(StaffUser::getId).toList()).stream()
                .collect(Collectors.groupingBy(ApprovalRequest::entityId, Collectors.mapping(
                        r -> new Pending(r.id(), r.action(), summary(r), r.requestedBy()), Collectors.toList())));
        return all.stream().map(s -> new Member(s.getId(), name(s), s.getEmail(), s.getRole(), s.getApprovalLimitUgx(), ceiling(s.getRole()),
                s.getRemovedAt() != null, permissions.existsByStaffIdAndPermissionAndWithdrawnAtIsNull(s.getId(), HealthDataAccess.PERMISSION),
                HealthDataAccess.eligible(s.getRole()), pending.getOrDefault(s.getId(), List.of()))).toList();
    }

    // ---- asking ----

    public ApprovalRequest requestRole(Actor actor, UUID staffId, String role, String reason) {
        Roles.require(actor, ROLES);
        StaffUser s = target(staffId);
        if (role == null || !ALL_ROLES.contains(role)) {
            throw ApiException.badRequest("invalid_role", "Choose one of the seven roles", "role");
        }
        if (s.getId().equals(actor.id())) {
            throw ApiException.forbidden("own_role", "You cannot change your own role");
        }
        if (role.equals(s.getRole())) {
            throw ApiException.conflict("no_change", name(s) + " already has that role");
        }
        return approvals.request(actor, "role_change", "staff_users", s.getId(), null, reason, role);
    }

    public ApprovalRequest requestLimit(Actor actor, UUID staffId, Long limit, String reason) {
        Roles.require(actor, ROLES);
        StaffUser s = target(staffId);
        if (limit == null || limit < 0) {
            throw ApiException.badRequest("invalid_limit", "Give the limit in UGX, zero or more", "limitUgx");
        }
        checkCeiling(s.getRole(), limit);
        return approvals.request(actor, "limit_change", "staff_users", s.getId(), limit, reason);
    }

    public ApprovalRequest requestHealth(Actor actor, UUID staffId, boolean grant, String reason) {
        Roles.require(actor, ROLES);
        StaffUser s = target(staffId);
        boolean holds = permissions.existsByStaffIdAndPermissionAndWithdrawnAtIsNull(s.getId(), HealthDataAccess.PERMISSION);
        if (grant) {
            if (!HealthDataAccess.eligible(s.getRole())) {
                throw ApiException.conflict("not_eligible", "Only underwriters and claims officers can be given the health-data permission");
            }
            if (holds) {
                throw ApiException.conflict("no_change", name(s) + " already has it");
            }
        } else if (!holds) {
            throw ApiException.conflict("no_change", name(s) + " does not have it");
        }
        return approvals.request(actor, grant ? "staff_permission_grant" : "staff_permission_withdraw", "staff_users", s.getId(), null, reason);
    }

    // ---- agreeing: called by the approval handlers, in the deciding transaction ----

    void applyRole(ApprovalRequest r, Actor approver) {
        StaffUser s = target(r.entityId());
        String role = r.payload();
        if (role == null || !ALL_ROLES.contains(role)) {
            throw ApiException.conflict("invalid_role", "The request does not name a role");
        }
        String from = s.getRole();
        s.setRole(role);
        // The new role may carry a lower ceiling: the limit follows it down rather than staying above it
        long ceiling = ceiling(role);
        if (s.getApprovalLimitUgx() > ceiling) {
            s.setApprovalLimitUgx(ceiling);
        }
        s.setUpdatedAt(OffsetDateTime.now());
        staff.save(s);
        if (!HealthDataAccess.eligible(role)) {
            withdrawHealth(s, approver, null);
        }
        audit.record(approver, "staff_role_changed", "staff_users", s.getId(), Map.of("from", from, "to", role));
    }

    void applyLimit(ApprovalRequest r, Actor approver) {
        StaffUser s = target(r.entityId());
        checkCeiling(s.getRole(), r.amountUgx());
        long from = s.getApprovalLimitUgx();
        s.setApprovalLimitUgx(r.amountUgx());
        s.setUpdatedAt(OffsetDateTime.now());
        staff.save(s);
        audit.record(approver, "staff_limit_changed", "staff_users", s.getId(), Map.of("from", from, "to", r.amountUgx()));
    }

    void applyGrant(ApprovalRequest r, Actor approver) {
        StaffUser s = target(r.entityId());
        if (!HealthDataAccess.eligible(s.getRole())) {
            throw ApiException.conflict("not_eligible", "This person's role can no longer hold the health-data permission");
        }
        if (permissions.existsByStaffIdAndPermissionAndWithdrawnAtIsNull(s.getId(), HealthDataAccess.PERMISSION)) {
            throw ApiException.conflict("no_change", "They already have it");
        }
        StaffPermission p = new StaffPermission();
        p.setInsurerId(s.getInsurerId());
        p.setStaff(s);
        p.setPermission(HealthDataAccess.PERMISSION);
        p.setGrantedBy(staff.getReferenceById(approver.id()));
        p.setApproval(approvalRows.getReferenceById(r.id()));
        permissions.save(p);
        audit.record(approver, "staff_permission_granted", "staff_users", s.getId(), Map.of("permission", HealthDataAccess.PERMISSION));
    }

    void applyWithdraw(ApprovalRequest r, Actor approver) {
        StaffUser s = target(r.entityId());
        if (!withdrawHealth(s, approver, r.id())) {
            throw ApiException.conflict("no_change", "They no longer have it");
        }
    }

    // ---- internals ----

    private boolean withdrawHealth(StaffUser s, Actor by, UUID approvalId) {
        boolean any = false;
        for (StaffPermission p : permissions.findByStaffIdAndWithdrawnAtIsNull(s.getId())) {
            if (HealthDataAccess.PERMISSION.equals(p.getPermission())) {
                p.setWithdrawnBy(staff.getReferenceById(by.id()));
                p.setWithdrawnAt(OffsetDateTime.now());
                permissions.save(p);
                any = true;
            }
        }
        if (any) {
            audit.record(by, "staff_permission_withdrawn", "staff_users", s.getId(), Map.of("permission", HealthDataAccess.PERMISSION));
        }
        return any;
    }

    private void checkCeiling(String role, long limit) {
        long ceiling = ceiling(role);
        if (limit > ceiling) {
            throw ApiException.badRequest("above_ceiling", "A " + role.replace('_', ' ') + " can be given at most UGX "
                    + String.format("%,d", ceiling) + ". Higher amounts go to a claims manager.", "limitUgx");
        }
    }

    /** The most a role's limit can be; no row means zero, so a role never gets money-releasing power by omission. */
    long ceiling(String role) {
        Long c = jdbc.queryForObject("select coalesce(max(ceiling_ugx), 0) from role_permission where insurer_id = ? and role = ? and permission = ?",
                Long.class, InsurerContext.require(), role, LIMIT_PERMISSION);
        return c == null ? 0 : c;
    }

    private StaffUser target(UUID id) {
        return staff.findById(id).filter(s -> s.getInsurerId().equals(InsurerContext.require()))
                .orElseThrow(() -> ApiException.notFound("staff_not_found", "No such person"));
    }

    String summary(ApprovalRequest r) {
        return switch (r.action()) {
            case "role_change" -> "Change role to " + (r.payload() == null ? "?" : r.payload().replace('_', ' '));
            case "limit_change" -> "Set approval limit to UGX " + String.format("%,d", r.amountUgx());
            case "staff_permission_grant" -> "Give the health-data permission";
            default -> "Take away the health-data permission";
        };
    }

    private static String name(StaffUser s) {
        return s.getFirstName() + (s.getMiddleName() == null ? "" : " " + s.getMiddleName()) + " " + s.getSurname();
    }
}
