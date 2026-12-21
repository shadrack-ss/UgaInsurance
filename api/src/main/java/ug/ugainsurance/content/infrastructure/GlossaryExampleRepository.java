package ug.ugainsurance.content.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.GlossaryExample;

/**
 * Reads and writes {@link GlossaryExample} rows. Finders: {@code findByProductId}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface GlossaryExampleRepository extends JpaRepository<GlossaryExample, UUID> {

    List<GlossaryExample> findByProductId(UUID productId);
}
