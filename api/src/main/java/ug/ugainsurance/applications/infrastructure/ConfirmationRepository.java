package ug.ugainsurance.applications.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.Confirmation;

/**
 * Reads and writes {@link Confirmation} rows. Finders: {@code findByQuoteId}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ConfirmationRepository extends JpaRepository<Confirmation, UUID> {

    Optional<Confirmation> findByQuoteId(UUID quoteId);
}
