package ug.ugainsurance.claims.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.ClaimEvent;

/**
 * Reads and writes {@link ClaimEvent} rows. Finders: {@code findByClaimIdOrderByAtAsc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ClaimEventRepository extends JpaRepository<ClaimEvent, UUID> {

    List<ClaimEvent> findByClaimIdOrderByAtAsc(UUID claimId);
}
