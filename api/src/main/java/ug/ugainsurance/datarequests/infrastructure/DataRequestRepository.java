package ug.ugainsurance.datarequests.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.datarequests.domain.DataRequest;

/** Reads and writes {@link DataRequest} rows. Finders: the queue by due date, a client's own, those routed to one officer. */
public interface DataRequestRepository extends JpaRepository<DataRequest, UUID> {

    Optional<DataRequest> findByIdAndInsurerId(UUID id, UUID insurerId);

    Optional<DataRequest> findById(UUID id);

    List<DataRequest> findByInsurerIdAndStatusInOrderByDueAtAsc(UUID insurerId, Collection<String> statuses);

    List<DataRequest> findByInsurerIdOrderByCreatedAtDesc(UUID insurerId);

    List<DataRequest> findByClientIdAndInsurerIdOrderByCreatedAtDesc(UUID clientId, UUID insurerId);

    List<DataRequest> findByInsurerIdAndRoutedToIdAndStatusInOrderByDueAtAsc(UUID insurerId, UUID routedToId, Collection<String> statuses);

    boolean existsByClientIdAndTypeAndStatusIn(UUID clientId, String type, Collection<String> statuses);
}
