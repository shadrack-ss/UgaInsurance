package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.accounts.domain.Client;

import java.util.Optional;
import java.util.UUID;

/**
 * Reads and writes {@link Client} rows. Finders: {@code findByInsurerIdAndPhone}.
 *
 * <p>Finders are named after what they match. Where the table is per insurer, the calling service passes the
 * current insurer so one insurer never reads another's rows (SDD 5.2.5); this interface adds no rules of its
 * own.
 */
public interface ClientRepository extends JpaRepository<Client, UUID> {

    Optional<Client> findByInsurerIdAndPhone(UUID insurerId, String phone);

    /** Registered clients whose name or phone contains, the text (staff search, FR-S-12). */
    @org.springframework.data.jpa.repository.Query("""
            select c from Client c where c.insurerId = :insurer and c.status <> 'pending'
              and (lower(concat(coalesce(c.firstName, ''), ' ', coalesce(c.surname, ''))) like :name or c.phone like :phone)
            order by c.surname, c.firstName""")
    java.util.List<ug.ugainsurance.accounts.domain.Client> search(@org.springframework.data.repository.query.Param("insurer") UUID insurer,
            @org.springframework.data.repository.query.Param("name") String name,
            @org.springframework.data.repository.query.Param("phone") String phone,
            org.springframework.data.domain.Pageable page);
}
