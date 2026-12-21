package ug.ugainsurance.staff;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.shared.security.Actor;
import ug.ugainsurance.staff.infrastructure.StaffPermissionRepository;

import java.util.Set;

/**
 * Who may see health data (SRS FR-S-18, SDD 5.2.2): health answers on proposal forms, medical
 * documents, and claim details that describe an illness, injury or treatment. Only underwriters
 * and claims officers who hold the health_data permission; everyone else sees it hidden and
 * cannot decide applications or claims that contain it.
 */
@Service
public class HealthDataAccess {

    public static final String PERMISSION = "health_data";
    /**
     * Only these two roles can hold the permission, and the grant screen offers it only to them: the content,
     * finance and compliance roles never need to read an illness or an injury (SDD 5.2.2).
     */
    static final Set<String> ELIGIBLE_ROLES = Set.of("underwriter", "claims_officer");

    private final StaffPermissionRepository permissions;

    public HealthDataAccess(StaffPermissionRepository permissions) {
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public boolean canSee(Actor actor) {
        return actor != null && "staff".equals(actor.type()) && ELIGIBLE_ROLES.contains(actor.role())
                && permissions.existsByStaffIdAndPermissionAndWithdrawnAtIsNull(actor.id(), PERMISSION);
    }

    /** Whether this person holds the permission, by id (for assigning health applications, FR-S-18). */
    @Transactional(readOnly = true)
    public boolean holds(java.util.UUID staffId, String role) {
        return ELIGIBLE_ROLES.contains(role) && permissions.existsByStaffIdAndPermissionAndWithdrawnAtIsNull(staffId, PERMISSION);
    }

    /** Whether the role can hold the permission at all (the grant screen offers it only then). */
    public static boolean eligible(String role) {
        return ELIGIBLE_ROLES.contains(role);
    }
}
