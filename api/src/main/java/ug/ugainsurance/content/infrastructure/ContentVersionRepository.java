package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.content.domain.ContentVersion;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link ContentVersion} rows. Finders: {@code findByIdAndInsurerId}, {@code
 * findByProductIdOrderByVersionNoDesc}, {@code findByProductIdAndLanguageOrderByVersionNoDesc}, {@code
 * findByProductIdAndLanguageAndStatus}, {@code findByInsurerIdAndStatusOrderBySubmittedAtAsc}, {@code
 * findByStatusAndPublishAtLessThanEqual}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ContentVersionRepository extends JpaRepository<ContentVersion, UUID> {

    Optional<ContentVersion> findByIdAndInsurerId(UUID id, UUID insurerId);

    List<ContentVersion> findByProductIdOrderByVersionNoDesc(UUID productId);

    List<ContentVersion> findByProductIdAndLanguageOrderByVersionNoDesc(UUID productId, String language);

    Optional<ContentVersion> findByProductIdAndLanguageAndStatus(UUID productId, String language, String status);

    List<ContentVersion> findByInsurerIdAndStatusOrderBySubmittedAtAsc(UUID insurerId, String status);

    @Query("select coalesce(max(v.versionNo), 0) from ContentVersion v where v.product.id = :productId and v.language = :language")
    int maxVersionNo(UUID productId, String language);

    List<ContentVersion> findByStatusAndPublishAtLessThanEqual(String status, OffsetDateTime at);
}
