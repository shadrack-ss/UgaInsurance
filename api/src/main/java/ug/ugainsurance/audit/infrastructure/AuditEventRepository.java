package ug.ugainsurance.audit.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.audit.domain.AuditEvent;

import java.util.List;
import java.util.UUID;

/**
 * Reads and writes {@link AuditEvent} rows. Finders: {@code findByInsurerIdOrderBySeqAsc}, {@code
 * findTop100ByInsurerIdAndActionAndAtAfterOrderByAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    List<AuditEvent> findByInsurerIdOrderBySeqAsc(UUID insurerId);

    List<AuditEvent> findTop100ByInsurerIdAndActionAndAtAfterOrderByAtDesc(UUID insurerId, String action, java.time.OffsetDateTime after);
}
