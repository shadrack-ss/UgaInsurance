package ug.ugainsurance.staff.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.staff.domain.StaffPermission;

import java.util.List;
import java.util.UUID;

/**
 * Reads and writes {@link StaffPermission} rows. Finders: {@code findByStaffIdAndWithdrawnAtIsNull}, {@code
 * existsByStaffIdAndPermissionAndWithdrawnAtIsNull}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface StaffPermissionRepository extends JpaRepository<StaffPermission, UUID> {

    List<StaffPermission> findByStaffIdAndWithdrawnAtIsNull(UUID staffId);

    boolean existsByStaffIdAndPermissionAndWithdrawnAtIsNull(UUID staffId, String permission);
}
