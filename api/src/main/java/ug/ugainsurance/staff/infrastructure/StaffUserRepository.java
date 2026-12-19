package ug.ugainsurance.staff.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.staff.domain.StaffUser;

import java.util.Optional;
import java.util.UUID;

public interface StaffUserRepository extends JpaRepository<StaffUser, UUID> {

    /** Staff are found by the provider's user ID, never by email (SDD 5.2.1 iv). */
    Optional<StaffUser> findByInsurerIdAndIdpSubject(UUID insurerId, String idpSubject);

    java.util.List<StaffUser> findByInsurerIdAndRoleAndRemovedAtIsNull(UUID insurerId, String role);
}
