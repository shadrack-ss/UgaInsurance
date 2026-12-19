package ug.ugainsurance.applications.infrastructure;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.Policy;

public interface PolicyRepository extends JpaRepository<Policy, UUID> {

    Optional<Policy> findByIdAndInsurerId(UUID id, UUID insurerId);

    Optional<Policy> findByConfirmationId(UUID confirmationId);

    List<Policy> findByClientIdOrderByCreatedAtDesc(UUID clientId);
}
