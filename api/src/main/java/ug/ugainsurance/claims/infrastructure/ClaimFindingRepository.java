package ug.ugainsurance.claims.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.ClaimFinding;

public interface ClaimFindingRepository extends JpaRepository<ClaimFinding, UUID> {

    List<ClaimFinding> findByClaimIdOrderByCreatedAtAsc(UUID claimId);
}
