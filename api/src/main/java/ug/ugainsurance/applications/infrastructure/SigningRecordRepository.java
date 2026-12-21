package ug.ugainsurance.applications.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.SigningRecord;

/**
 * Reads and writes {@link SigningRecord} rows. Finders: {@code findFirstByApplicationIdOrderByCreatedAtDesc}, {@code
 * findByApplicationIdAndLockedUntilAfter}, {@code countByApplicationIdAndCreatedAtAfter}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface SigningRecordRepository extends JpaRepository<SigningRecord, UUID> {

    Optional<SigningRecord> findFirstByApplicationIdOrderByCreatedAtDesc(UUID applicationId);

    List<SigningRecord> findByApplicationIdAndLockedUntilAfter(UUID applicationId, OffsetDateTime at);

    long countByApplicationIdAndCreatedAtAfter(UUID applicationId, OffsetDateTime after);
}
