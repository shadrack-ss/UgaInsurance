package ug.ugainsurance.audit.infrastructure;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.audit.domain.RecordView;

/** Reads and writes {@link RecordView} rows: who opened a client's record, and why (FR-S-12). */
public interface RecordViewRepository extends JpaRepository<RecordView, UUID> {

    List<RecordView> findTop20ByInsurerIdAndClientIdOrderByViewedAtDesc(UUID insurerId, UUID clientId);

    boolean existsByInsurerIdAndStaffIdAndClientIdAndViewedAtAfter(UUID insurerId, UUID staffId, UUID clientId, OffsetDateTime after);
}
