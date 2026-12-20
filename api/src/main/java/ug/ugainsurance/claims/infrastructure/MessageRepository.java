package ug.ugainsurance.claims.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.Message;

public interface MessageRepository extends JpaRepository<Message, UUID> {

    List<Message> findByClaimIdOrderBySentAtAsc(UUID claimId);
}
