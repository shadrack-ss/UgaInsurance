package ug.ugainsurance.claims.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.Claim;

public interface ClaimRepository extends JpaRepository<Claim, UUID> {

    Optional<Claim> findByIdAndInsurerId(UUID id, UUID insurerId);

    Optional<Claim> findByClientIdAndClientDraftId(UUID clientId, String clientDraftId);

    List<Claim> findByClientIdOrderByReportedAtDesc(UUID clientId);

    List<Claim> findByInsurerIdAndStatusInOrderByReportedAtAsc(UUID insurerId, Collection<String> statuses);

    List<Claim> findByInsurerIdAndStatusInAndDecidedAtAfterOrderByDecidedAtDesc(UUID insurerId, Collection<String> statuses,
                                                                                  java.time.OffsetDateTime after);
}
