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

    StaffMeController(StaffUserRepository staff, HealthDataAccess health, AuditLog audit) {
        this.staff = staff;
        this.health = health;
        this.audit = audit;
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
}
