package ug.ugainsurance.learn.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.learn.domain.ReadingProgress;

/**
 * Reads and writes {@link ReadingProgress} rows. Finders: {@code findByClientIdAndCardIdIn}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ReadingProgressRepository extends JpaRepository<ReadingProgress, UUID> {

    List<ReadingProgress> findByClientIdAndCardIdIn(UUID clientId, Collection<UUID> cardIds);
}
