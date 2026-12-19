package ug.ugainsurance.payments.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.payments.domain.PaymentSchedule;

public interface PaymentScheduleRepository extends JpaRepository<PaymentSchedule, UUID> {

    List<PaymentSchedule> findByPolicyIdOrderByDueDateAsc(UUID policyId);
}
