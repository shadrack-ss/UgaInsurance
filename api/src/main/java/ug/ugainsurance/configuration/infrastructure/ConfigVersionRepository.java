package ug.ugainsurance.configuration.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.configuration.domain.ConfigVersion;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link ConfigVersion} rows. Finders: {@code
 * findFirstByInsurerIdAndKindAndEntityIdAndStatusInOrderByVersionDesc}, {@code
 * findByStatusAndActiveFromLessThanEqual}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ConfigVersionRepository extends JpaRepository<ConfigVersion, UUID> {

    Optional<ConfigVersion> findFirstByInsurerIdAndKindAndEntityIdAndStatusInOrderByVersionDesc(
            UUID insurerId, String kind, UUID entityId, Collection<String> statuses);

    @Query("select coalesce(max(c.version), 0) from ConfigVersion c where c.insurerId = :insurerId and c.kind = :kind and c.entityId = :entityId")
    int maxVersion(UUID insurerId, String kind, UUID entityId);

    List<ConfigVersion> findByStatusAndActiveFromLessThanEqual(String status, OffsetDateTime at);
}
