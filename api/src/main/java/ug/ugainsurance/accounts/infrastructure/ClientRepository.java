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
}
