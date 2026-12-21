package ug.ugainsurance.privacy.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.privacy.domain.Consent;

import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link Consent} rows. Finders: {@code
 * findFirstByClientIdAndPurposeAndApplicationIdIsNullOrderByRecordedAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ConsentRepository extends JpaRepository<Consent, UUID> {

    /** The latest account-level answer for a purpose (health consent per application is separate). */
    Optional<Consent> findFirstByClientIdAndPurposeAndApplicationIdIsNullOrderByRecordedAtDesc(UUID clientId, String purpose);
}
