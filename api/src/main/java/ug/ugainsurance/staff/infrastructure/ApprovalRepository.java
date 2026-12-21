package ug.ugainsurance.staff.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.staff.domain.Approval;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Reads and writes {@link Approval} rows. Finders: {@code findByInsurerIdAndStatusOrderByRequestedAtAsc}, {@code
 * findByInsurerIdAndRequestedByIdOrderByRequestedAtDesc}, {@code
 * findByInsurerIdAndStatusNotAndDecidedAtAfterOrderByDecidedAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ApprovalRepository extends JpaRepository<Approval, UUID> {

    List<Approval> findByInsurerIdAndStatusOrderByRequestedAtAsc(UUID insurerId, String status);

    List<Approval> findByInsurerIdAndRequestedByIdOrderByRequestedAtDesc(UUID insurerId, UUID requestedBy);

    List<Approval> findByInsurerIdAndStatusNotAndDecidedAtAfterOrderByDecidedAtDesc(UUID insurerId, String status, OffsetDateTime after);
}
