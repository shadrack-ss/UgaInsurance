package ug.ugainsurance.configuration.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.configuration.domain.Insurer;

import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link Insurer} rows. Finders: {@code findByCode}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface InsurerRepository extends JpaRepository<Insurer, UUID> {

    Optional<Insurer> findByCode(String code);
}
