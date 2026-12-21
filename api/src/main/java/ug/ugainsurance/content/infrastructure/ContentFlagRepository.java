package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ug.ugainsurance.content.domain.ContentFlag;

import java.util.List;
import java.util.UUID;

/**
 * Reads and writes {@link ContentFlag} rows. Finders: {@code findByVersionIdOrderByCreatedAtAsc}, {@code deleteByVersion}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ContentFlagRepository extends JpaRepository<ContentFlag, UUID> {

    List<ContentFlag> findByVersionIdOrderByCreatedAtAsc(UUID versionId);

    @Modifying
    @Query("delete from ContentFlag f where f.version.id = :versionId")
    void deleteByVersion(UUID versionId);
}
