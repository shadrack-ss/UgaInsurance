package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.accounts.domain.Client;

import java.util.Optional;
import java.util.UUID;

public interface ClientRepository extends JpaRepository<Client, UUID> {

    Optional<Client> findByInsurerIdAndPhone(UUID insurerId, String phone);
}
