package ug.ugainsurance.configuration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.configuration.domain.Insurer;
import ug.ugainsurance.configuration.infrastructure.InsurerRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The configuration module's public face for insurers: find one by its code (the
 * {@code X-Insurer} header), see which modules it has switched on (SDD 6.3), and list them for
 * scheduled jobs. Lookups are cached for a minute, so a change in the dashboard takes effect
 * within a minute without a restart.
 */
@Service
public class InsurerDirectory {

    /** The module switches in insurers.enabled_modules. */
    public enum Module { LEARN, APPLY, CLAIM }

    /** What a request needs to know about its insurer. */
    public record InsurerInfo(UUID id, String code, Map<String, Object> enabledModules) {

        public boolean enabled(Module module) {
            // Missing switch = on, so a new module is not hidden by an older settings row
            return !Boolean.FALSE.equals(enabledModules.get(module.name().toLowerCase()));
        }
    }

    private static final Duration CACHE_FOR = Duration.ofMinutes(1);

    private record Cached(Optional<InsurerInfo> info, Instant until) {
    }

    private final InsurerRepository insurers;
    private final Clock clock;
    private final ConcurrentHashMap<String, Cached> byCode = new ConcurrentHashMap<>();

    @Autowired
    public InsurerDirectory(InsurerRepository insurers) {
        this(insurers, Clock.systemUTC());
    }

    InsurerDirectory(InsurerRepository insurers, Clock clock) {
        this.insurers = insurers;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<InsurerInfo> findByCode(String code) {
        Instant now = clock.instant();
        Cached cached = byCode.get(code);
        if (cached != null && cached.until().isAfter(now)) {
            return cached.info();
        }
        Optional<InsurerInfo> info = insurers.findByCode(code).map(InsurerDirectory::toInfo);
        byCode.put(code, new Cached(info, now.plus(CACHE_FOR)));
        return info;
    }

    public Optional<UUID> findIdByCode(String code) {
        return findByCode(code).map(InsurerInfo::id);
    }

    @Transactional(readOnly = true)
    public List<UUID> allIds() {
        return insurers.findAll().stream().map(Insurer::getId).toList();
    }

    /** Drop the cache, e.g. after the dashboard changes an insurer's settings. */
    public void evict(String code) {
        byCode.remove(code);
    }

    private static InsurerInfo toInfo(Insurer insurer) {
        Map<String, Object> modules = insurer.getEnabledModules() == null ? Map.of() : Map.copyOf(insurer.getEnabledModules());
        return new InsurerInfo(insurer.getId(), insurer.getCode(), modules);
    }
}
