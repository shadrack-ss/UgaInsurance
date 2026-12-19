package ug.ugainsurance.applications.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.Confirmation;

public interface ConfirmationRepository extends JpaRepository<Confirmation, UUID> {

    Optional<Confirmation> findByQuoteId(UUID quoteId);
}
