package ug.ugainsurance.claims.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.ClaimEvent;

public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {

    List<ClaimEvent> findByClaimIdOrderByAtAsc(UUID claimId);
}
