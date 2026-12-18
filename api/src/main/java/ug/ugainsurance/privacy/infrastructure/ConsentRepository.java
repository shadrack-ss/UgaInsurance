package ug.ugainsurance.privacy.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.privacy.domain.Consent;

import java.util.Optional;
import java.util.UUID;

public interface ConsentRepository extends JpaRepository<Consent, UUID> {

    /** The latest account-level answer for a purpose (health consent per application is separate). */
    Optional<Consent> findFirstByClientIdAndPurposeAndApplicationIdIsNullOrderByRecordedAtDesc(UUID clientId, String purpose);
}
