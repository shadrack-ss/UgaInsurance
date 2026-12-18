package ug.ugainsurance.content.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.content.domain.Product;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {

    List<Product> findByInsurerIdOrderByNameAsc(UUID insurerId);

    Optional<Product> findByIdAndInsurerId(UUID id, UUID insurerId);

    boolean existsByInsurerIdAndCode(UUID insurerId, String code);
}
