package ug.ugainsurance.learn.infrastructure;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.learn.domain.ReadingProgress;

public interface ReadingProgressRepository extends JpaRepository<ReadingProgress, UUID> {

    List<ReadingProgress> findByClientIdAndCardIdIn(UUID clientId, Collection<UUID> cardIds);
}
