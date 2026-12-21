package ug.ugainsurance.complaints.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.complaints.domain.Complaint;

/** Reads and writes {@link Complaint} rows. Finders: the staff queue by reply-by date, a client's own, one by id. */
public interface ComplaintRepository extends JpaRepository<Complaint, UUID> {

    Optional<Complaint> findByIdAndInsurerId(UUID id, UUID insurerId);

    List<Complaint> findByInsurerIdAndStatusInOrderByReplyByAsc(UUID insurerId, Collection<String> statuses);

    List<Complaint> findByInsurerIdOrderByCreatedAtDesc(UUID insurerId);

    List<Complaint> findByClientIdAndInsurerIdOrderByCreatedAtDesc(UUID clientId, UUID insurerId);
}
