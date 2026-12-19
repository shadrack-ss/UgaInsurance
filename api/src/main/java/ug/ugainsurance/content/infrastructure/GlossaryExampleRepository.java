package ug.ugainsurance.content.infrastructure;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.GlossaryExample;

public interface GlossaryExampleRepository extends JpaRepository<GlossaryExample, UUID> {

    List<GlossaryExample> findByProductId(UUID productId);
}
