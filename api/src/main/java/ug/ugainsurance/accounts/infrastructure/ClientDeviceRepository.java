package ug.ugainsurance.accounts.infrastructure;

import org.springframework.data.jpa.repository.JpaRepository;
import ug.ugainsurance.accounts.domain.ClientDevice;

import java.util.Optional;
import java.util.UUID;

public interface ClientDeviceRepository extends JpaRepository<ClientDevice, UUID> {

    Optional<ClientDevice> findByClientIdAndDeviceId(UUID clientId, String deviceId);
}
