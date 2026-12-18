package ug.ugainsurance.audit.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.audit.domain.AuditEvent;

import java.util.List;
import java.util.UUID;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {

    List<AuditEvent> findByInsurerIdOrderBySeqAsc(UUID insurerId);
}
