package ug.ugainsurance.staff.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ug.ugainsurance.audit.AuditLog;
import ug.ugainsurance.shared.security.ActorAuthentication;
import ug.ugainsurance.shared.web.ApiException;
import ug.ugainsurance.staff.HealthDataAccess;
import ug.ugainsurance.staff.domain.StaffUser;
import ug.ugainsurance.staff.infrastructure.StaffUserRepository;

import java.util.List;
import java.util.Map;

/**
 * HTTP face of Staff: GET /v1/staff/me, GET /v1/staff/security/refused-sign-ins.
 *
 * <p>Thin on purpose: it reads the request, asks the current actor (staff token, checked by SecurityConfig)
 * who is calling, hands over to StaffUserRepository / HealthDataAccess / AuditLog / SignInAlerts, and returns
 * what it gives back. Every rule, role check and state change lives in the service, so the same rule holds
 * however it is reached (SDD 2.2).
 */
@RestController
@RequestMapping("/v1/staff")
@Tag(name = "Staff")
class StaffMeController {

    record StaffMe(String id, String firstName, String middleName, String surname, String email, String role,
                   long approvalLimitUgx, boolean healthAccess, List<String> permissions) {
    }

    private final StaffUserRepository staff;
    private final HealthDataAccess health;
    private final AuditLog audit;
    private final ug.ugainsurance.staff.SignInAlerts alerts;

    StaffMeController(StaffUserRepository staff, HealthDataAccess health, AuditLog audit, ug.ugainsurance.staff.SignInAlerts alerts) {
        this.staff = staff;
        this.health = health;
        this.audit = audit;
        this.alerts = alerts;
    }

    /**
     * Called by the dashboard right after sign-in. 403 with code {@code no_access} or
     * {@code wrong_domain} means: show "No access yet". The sign-in is written to the audit log.
     */
    @GetMapping("/me")
    @Operation(summary = "The signed-in staff member, or why they have no access (FR-S-19)")
    @Transactional
    StaffMe me() {
        ActorAuthentication auth = (ActorAuthentication) SecurityContextHolder.getContext().getAuthentication();
        if (auth.actor() == null || !"staff".equals(auth.actor().type())) {
            if (auth.problem() != null && ug.ugainsurance.shared.tenant.InsurerContext.current().isPresent()) {
                alerts.recordRefusal(auth);
            }
            String code = auth.problem() == null ? "forbidden" : auth.problem();
            throw new ApiException(HttpStatus.FORBIDDEN, code, auth.problem() == null
                    ? "This is for insurer staff"
                    : "Your organisation account is not linked to a UgaInsurance staff account. Ask your administrator to invite you.");
        }
        StaffUser s = staff.findById(auth.actor().id()).orElseThrow();
        boolean healthAccess = health.canSee(auth.actor());
        audit.record(auth.actor(), "staff_sign_in", "staff_users", s.getId(), Map.of("role", s.getRole()));
        return new StaffMe(s.getId().toString(), s.getFirstName(), s.getMiddleName(), s.getSurname(), s.getEmail(),
                s.getRole(), s.getApprovalLimitUgx(), healthAccess,
                healthAccess ? List.of(HealthDataAccess.PERMISSION) : List.of());
    }

    /** Administrators: refused sign-ins in the last days (SDD 5.2.1 iv). */
    @GetMapping("/security/refused-sign-ins")
    @Operation(summary = "Recent refused staff sign-ins (administrators)")
    List<ug.ugainsurance.staff.SignInAlerts.Refusal> refused(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "7") int days) {
        ActorAuthentication auth = (ActorAuthentication) SecurityContextHolder.getContext().getAuthentication();
        ug.ugainsurance.shared.security.Roles.require(auth.actor(), ug.ugainsurance.shared.security.Roles.ADMINISTRATOR);
        return alerts.recent(Math.min(Math.max(days, 1), 90));
    }
}
