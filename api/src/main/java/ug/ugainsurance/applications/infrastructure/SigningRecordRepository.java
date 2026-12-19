package ug.ugainsurance.applications.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.applications.domain.SigningRecord;

public interface SigningRecordRepository extends JpaRepository<SigningRecord, UUID> {

    Optional<SigningRecord> findFirstByApplicationIdOrderByCreatedAtDesc(UUID applicationId);

    List<SigningRecord> findByApplicationIdAndLockedUntilAfter(UUID applicationId, OffsetDateTime at);

    long countByApplicationIdAndCreatedAtAfter(UUID applicationId, OffsetDateTime after);
}
