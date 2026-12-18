package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.Check;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface CheckRepository extends JpaRepository<Check, UUID> {

    List<Check> findByCardIdIn(Collection<UUID> cardIds);
}
