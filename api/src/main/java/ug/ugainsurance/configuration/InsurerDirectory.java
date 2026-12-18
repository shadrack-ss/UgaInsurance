package ug.ugainsurance.configuration;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.configuration.domain.Insurer;
import ug.ugainsurance.configuration.infrastructure.InsurerRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The configuration module's public face for insurers: look one up by its code (from the
 * {@code X-Insurer} header) and list them for scheduled jobs. Codes are cached; insurers are
 * added rarely.
 */
@Service
public class InsurerDirectory {

    private final InsurerRepository insurers;
    private final ConcurrentHashMap<String, UUID> idsByCode = new ConcurrentHashMap<>();

    public InsurerDirectory(InsurerRepository insurers) {
        this.insurers = insurers;
    }

    @Transactional(readOnly = true)
    public Optional<UUID> findIdByCode(String code) {
        UUID cached = idsByCode.get(code);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<UUID> found = insurers.findByCode(code).map(Insurer::getId);
        found.ifPresent(id -> idsByCode.put(code, id));
        return found;
    }

    @Transactional(readOnly = true)
    public List<UUID> allIds() {
        return insurers.findAll().stream().map(Insurer::getId).toList();
    }
}
