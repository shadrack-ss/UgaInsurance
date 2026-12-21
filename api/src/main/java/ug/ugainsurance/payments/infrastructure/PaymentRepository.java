package ug.ugainsurance.payments.infrastructure;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import ug.ugainsurance.payments.domain.Payment;

/**
 * Reads and writes {@link Payment} rows. Finders: {@code findByIdAndInsurerId}, {@code findByPolicyIdOrderByInitiatedAtDesc},
 * {@code findByPolicyIdAndStatusIn}, {@code findByStatusInAndInitiatedAtAfter}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    Optional<Payment> findByIdAndInsurerId(UUID id, UUID insurerId);

    /** Locks the row while a callback, status check or the job settles it, so it is settled once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.reference = ?1")
    Optional<Payment> lockByReference(String reference);

    List<Payment> findByPolicyIdOrderByInitiatedAtDesc(UUID policyId);

    List<Payment> findByPolicyIdAndStatusIn(UUID policyId, Collection<String> statuses);

    List<Payment> findByStatusInAndInitiatedAtAfter(Collection<String> statuses, OffsetDateTime after);
}
