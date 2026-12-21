package ug.ugainsurance.payments.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.payments.domain.PaymentSchedule;

/**
 * Reads and writes {@link PaymentSchedule} rows. Finders: {@code findByPolicyIdOrderByDueDateAsc}, {@code
 * findByStatusAndDueDateBefore}, {@code findByStatusAndDueDateBetweenAndRemindedAtIsNull}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface PaymentScheduleRepository extends JpaRepository<PaymentSchedule, UUID> {

    List<PaymentSchedule> findByPolicyIdOrderByDueDateAsc(UUID policyId);

    List<PaymentSchedule> findByStatusAndDueDateBefore(String status, java.time.LocalDate date);

    List<PaymentSchedule> findByStatusAndDueDateBetweenAndRemindedAtIsNull(String status, java.time.LocalDate from, java.time.LocalDate to);
}
