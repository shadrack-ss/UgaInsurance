package ug.ugainsurance.claims.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.Message;

/**
 * Reads and writes {@link Message} rows. Finders: {@code findByClaimIdOrderBySentAtAsc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface MessageRepository extends JpaRepository<Message, UUID> {

    List<Message> findByClaimIdOrderBySentAtAsc(UUID claimId);
}
