package ug.ugainsurance.applications.infrastructure;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.Policy;

/**
 * Reads and writes {@link Policy} rows. Finders: {@code findByIdAndInsurerId}, {@code findByConfirmationId}, {@code
 * findByClientIdOrderByCreatedAtDesc}, {@code findByStatus}, {@code
 * findByInsurerIdAndStatusInOrderByUpdatedAtAsc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface PolicyRepository extends JpaRepository<Policy, UUID> {

    Optional<Policy> findByIdAndInsurerId(UUID id, UUID insurerId);

    Optional<Policy> findByConfirmationId(UUID confirmationId);

    List<Policy> findByClientIdOrderByCreatedAtDesc(UUID clientId);

    List<Policy> findByStatusInAndEndDateBetween(Collection<String> status, LocalDate from, LocalDate to);

    List<Policy> findByStatusAndEndDateBefore(String status, LocalDate day);

    List<Policy> findByStatus(String status);

    List<Policy> findByInsurerIdAndStatusInOrderByUpdatedAtAsc(UUID insurerId, java.util.Collection<String> statuses);
}
