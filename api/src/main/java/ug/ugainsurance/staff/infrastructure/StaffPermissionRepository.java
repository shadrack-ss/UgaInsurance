package ug.ugainsurance.staff.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.staff.domain.StaffPermission;

import java.util.List;
import java.util.UUID;

public interface StaffPermissionRepository extends JpaRepository<StaffPermission, UUID> {

    List<StaffPermission> findByStaffIdAndWithdrawnAtIsNull(UUID staffId);

    boolean existsByStaffIdAndPermissionAndWithdrawnAtIsNull(UUID staffId, String permission);
}
