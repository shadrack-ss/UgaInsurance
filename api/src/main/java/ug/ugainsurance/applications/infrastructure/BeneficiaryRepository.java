package ug.ugainsurance.applications.infrastructure;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.applications.domain.Beneficiary;

public interface BeneficiaryRepository extends JpaRepository<Beneficiary, UUID> {

    List<Beneficiary> findByApplicationIdOrderByCreatedAtAsc(UUID applicationId);

    @Modifying
    @Query("delete from Beneficiary b where b.application.id = :applicationId")
    void deleteByApplication(UUID applicationId);
}
