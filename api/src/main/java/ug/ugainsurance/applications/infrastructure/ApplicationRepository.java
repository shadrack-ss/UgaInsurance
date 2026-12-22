package ug.ugainsurance.applications.infrastructure;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.applications.domain.Application;

/**
 * Reads and writes {@link Application} rows. Finders: {@code findByIdAndInsurerId}, {@code findByClientIdOrderByCreatedAtDesc},
 * {@code findByInsurerIdAndStatusInOrderBySubmittedAtAsc}, {@code
 * findByInsurerIdAndStatusAndDecidedAtAfterOrderByDecidedAtDesc}, {@code countByAssignedToIdAndStatusIn},
 * {@code findOpen}, {@code findByStatus}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ApplicationRepository extends JpaRepository<Application, UUID> {

    Optional<Application> findByIdAndInsurerId(UUID id, UUID insurerId);

    List<Application> findByClientIdOrderByCreatedAtDesc(UUID clientId);

    boolean existsByRenewsPolicyId(UUID renewsPolicyId);

    List<Application> findByInsurerIdAndStatusInOrderBySubmittedAtAsc(UUID insurerId, Collection<String> statuses);

    List<Application> findByInsurerIdAndStatusAndDecidedAtAfterOrderByDecidedAtDesc(UUID insurerId, String status, OffsetDateTime after);

    long countByAssignedToIdAndStatusIn(UUID staffId, Collection<String> statuses);

    @Query("select a from Application a where a.clientId = :clientId and a.productId = :productId and a.status in :statuses")
    List<Application> findOpen(UUID clientId, UUID productId, Collection<String> statuses);

    List<Application> findByStatus(String status);
}
