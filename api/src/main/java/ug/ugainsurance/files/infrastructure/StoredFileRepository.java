package ug.ugainsurance.files.infrastructure;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.files.domain.StoredFile;

/**
 * Reads and writes {@link StoredFile} rows. Finders: {@code findByIdAndInsurerId}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface StoredFileRepository extends JpaRepository<StoredFile, UUID> {

    Optional<StoredFile> findByIdAndInsurerId(UUID id, UUID insurerId);
}
