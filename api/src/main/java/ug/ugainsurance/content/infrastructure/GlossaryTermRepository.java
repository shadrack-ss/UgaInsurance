package ug.ugainsurance.content.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.GlossaryTerm;

/**
 * Reads and writes {@link GlossaryTerm} rows. Finders: {@code findByInsurerIdAndLanguageAndActiveTrueOrderByTermAsc}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface GlossaryTermRepository extends JpaRepository<GlossaryTerm, UUID> {

    List<GlossaryTerm> findByInsurerIdAndLanguageAndActiveTrueOrderByTermAsc(UUID insurerId, String language);
}
