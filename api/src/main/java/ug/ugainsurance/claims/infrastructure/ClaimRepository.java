package ug.ugainsurance.claims.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.claims.domain.Claim;

/**
 * Reads and writes {@link Claim} rows. Finders: {@code findByIdAndInsurerId}, {@code findByClientIdAndClientDraftId}, {@code
 * findByClientIdOrderByReportedAtDesc}, {@code findByInsurerIdAndStatusInOrderByReportedAtAsc}, {@code
 * findByInsurerIdAndStatusInAndDecidedAtAfterOrderByDecidedAtDesc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ClaimRepository extends JpaRepository<Claim, UUID> {

    Optional<Claim> findByIdAndInsurerId(UUID id, UUID insurerId);

    Optional<Claim> findByClientIdAndClientDraftId(UUID clientId, String clientDraftId);

    List<Claim> findByClientIdOrderByReportedAtDesc(UUID clientId);

    List<Claim> findByInsurerIdAndStatusInOrderByReportedAtAsc(UUID insurerId, Collection<String> statuses);

    List<Claim> findByInsurerIdAndStatusInAndDecidedAtAfterOrderByDecidedAtDesc(UUID insurerId, Collection<String> statuses,
                                                                                  java.time.OffsetDateTime after);

    /** Open claims not yet flagged as overdue; the job checks each one's target (Day 8). */
    List<Claim> findByStatusInAndOverdueFlaggedAtIsNull(Collection<String> statuses);

    /** Declined claims decided before a date and never sent for review; the job closes them (FR-C-12). */
    List<Claim> findByStatusAndDecidedAtBeforeAndReviewRequestedAtIsNull(String status, java.time.OffsetDateTime before);

    /** Paid claims paid before a date; the job closes them. */
    List<Claim> findByStatusAndPaidAtBefore(String status, java.time.OffsetDateTime before);
}
