package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.accounts.domain.OtpCode;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link OtpCode} rows. Finders: {@code countByInsurerIdAndPhoneAndCreatedAtAfter}, {@code
 * countByRequestedIpAndCreatedAtAfter}, {@code findFirstByInsurerIdAndPhoneOrderByCreatedAtDesc}, {@code
 * findFirstByInsurerIdAndPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface OtpCodeRepository extends JpaRepository<OtpCode, UUID> {

    long countByInsurerIdAndPhoneAndCreatedAtAfter(UUID insurerId, String phone, OffsetDateTime since);

    long countByRequestedIpAndCreatedAtAfter(String requestedIp, OffsetDateTime since);

    Optional<OtpCode> findFirstByInsurerIdAndPhoneOrderByCreatedAtDesc(UUID insurerId, String phone);

    Optional<OtpCode> findFirstByInsurerIdAndPhoneAndPurposeAndConsumedAtIsNullOrderByCreatedAtDesc(
            UUID insurerId, String phone, String purpose);
}
