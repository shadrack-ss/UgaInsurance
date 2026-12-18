package ug.ugainsurance.staff.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.staff.domain.Approval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface ApprovalRepository extends JpaRepository<Approval, UUID> {

    List<Approval> findByInsurerIdAndStatusOrderByRequestedAtAsc(UUID insurerId, String status);

    List<Approval> findByInsurerIdAndRequestedByIdOrderByRequestedAtDesc(UUID insurerId, UUID requestedBy);

    List<Approval> findByInsurerIdAndStatusNotAndDecidedAtAfterOrderByDecidedAtDesc(UUID insurerId, String status, OffsetDateTime after);
}
