package ug.ugainsurance.content.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.GlossaryTerm;

public interface GlossaryTermRepository extends JpaRepository<GlossaryTerm, UUID> {

    List<GlossaryTerm> findByInsurerIdAndLanguageAndActiveTrueOrderByTermAsc(UUID insurerId, String language);
}
