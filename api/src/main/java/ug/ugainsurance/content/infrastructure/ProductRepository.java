package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.Product;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link Product} rows. Finders: {@code findByInsurerIdOrderByNameAsc}, {@code findByIdAndInsurerId}, {@code
 * existsByInsurerIdAndCode}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ProductRepository extends JpaRepository<Product, UUID> {

    List<Product> findByInsurerIdOrderByNameAsc(UUID insurerId);

    Optional<Product> findByIdAndInsurerId(UUID id, UUID insurerId);

    boolean existsByInsurerIdAndCode(UUID insurerId, String code);
}
