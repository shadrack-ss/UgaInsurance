package ug.ugainsurance.configuration.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.configuration.domain.Insurer;

import java.util.Optional;
import java.util.UUID;

public interface InsurerRepository extends JpaRepository<Insurer, UUID> {

    Optional<Insurer> findByCode(String code);
}
