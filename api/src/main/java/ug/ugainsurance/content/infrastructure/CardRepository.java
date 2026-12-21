package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.Card;

import java.util.List;
import java.util.UUID;

/**
 * Reads and writes {@link Card} rows. Finders: {@code findByVersionIdOrderByPositionAsc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface CardRepository extends JpaRepository<Card, UUID> {

    List<Card> findByVersionIdOrderByPositionAsc(UUID versionId);
}
