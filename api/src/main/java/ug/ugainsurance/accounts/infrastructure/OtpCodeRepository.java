package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.accounts.domain.OtpCode;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    long countByInsurerIdAndPhoneAndCreatedAtAfter(UUID insurerId, String phone, OffsetDateTime since);

    long countByRequestedIpAndCreatedAtAfter(String requestedIp, OffsetDateTime since);

    Optional<OtpCode> findFirstByInsurerIdAndPhoneOrderByCreatedAtDesc(UUID insurerId, String phone);

    Optional<OtpCode> findFirstByInsurerIdAndPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            UUID insurerId, String phone, String purpose);
}
