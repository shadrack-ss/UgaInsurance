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
    public record InsurerInfo(UUID id, String code, String name, Map<String, Object> enabledModules,
                              Optional<StaffSignInSettings> staffSignIn, String privacyNoticeVersion,
                              String privacyNoticeChanges) {

        public boolean enabled(Module module) {
            // Missing switch = on, so a new module is not hidden by an older settings row
            return !Boolean.FALSE.equals(enabledModules.get(module.name().toLowerCase()));
        }
    }

    /**
     * How the insurer's staff sign in (insurers.settings.staffSignIn; SRS FR-S-19, SDD 6.6).
     *
     * @param provider "google_workspace", "microsoft_entra" or "oidc"
     * @param domain   only verified emails in this domain may sign in, e.g. "insurer.co.ug"
     * @param issuer   the provider's issuer address; tokens from any other issuer are refused
     * @param audience the audience staff tokens must carry; "ugainsurance-api" if not set
     * @param clientId the dashboard's client ID at the provider
     * @param requireSecondFactor refuse tokens that do not show a second factor in their amr claim
     *        (NFR-S-05). On unless the insurer turns it off, e.g. for Google Workspace, whose
     *        tokens do not carry amr and which enforces 2-step verification itself.
     */
    public record StaffSignInSettings(String provider, String domain, String issuer, String audience, String clientId,
                                      boolean requireSecondFactor) {
    }

    /** Used when an insurer has not set its own privacy notice version yet. */
    public static final String DEFAULT_NOTICE_VERSION = "1.0";

    /**
     * Every request looks its insurer up and insurers change rarely, so the answer is kept for a minute. The
     * cost: switching a module off for an insurer takes up to a minute to bite.
     */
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

    @Transactional(readOnly = true)
    public Optional<InsurerInfo> findById(UUID id) {
        return insurers.findById(id).flatMap(i -> findByCode(i.getCode()));
    }

    /** Every insurer, cached for a minute; used by staff sign-in to know the trusted issuers. */
    @Transactional(readOnly = true)
    public List<InsurerInfo> all() {
        Instant now = clock.instant();
        CachedList cached = allCache;
        if (cached != null && cached.until().isAfter(now)) {
            return cached.infos();
        }
        List<InsurerInfo> infos = insurers.findAll().stream().map(InsurerDirectory::toInfo).toList();
        allCache = new CachedList(infos, now.plus(CACHE_FOR));
        return infos;
    }

    /** Replaces how this insurer's staff sign in (insurers.settings.staffSignIn) and drops the cache so it applies at once. */
    @Transactional
    public void saveStaffSignIn(UUID insurerId, Map<String, Object> staffSignIn) {
        Insurer i = insurers.findById(insurerId).orElseThrow();
        Map<String, Object> settings = new java.util.HashMap<>(i.getSettings() == null ? Map.of() : i.getSettings());
        settings.put("staffSignIn", staffSignIn);
        i.setSettings(settings);
        i.setUpdatedAt(java.time.OffsetDateTime.now());
        insurers.save(i);
        evict(i.getCode());
    }

    /** Drop the cache, e.g. after the dashboard changes an insurer's settings. */
    public void evict(String code) {
        byCode.remove(code);
        allCache = null;
    }

    private record CachedList(List<InsurerInfo> infos, Instant until) {
    }

    private volatile CachedList allCache;

    private static InsurerInfo toInfo(Insurer insurer) {
        Map<String, Object> modules = insurer.getEnabledModules() == null ? Map.of() : Map.copyOf(insurer.getEnabledModules());
        Map<String, Object> settings = insurer.getSettings() == null ? Map.of() : insurer.getSettings();
        Optional<StaffSignInSettings> signIn = Optional.empty();
        if (settings.get("staffSignIn") instanceof Map<?, ?> m && m.get("issuer") instanceof String issuer
                && m.get("domain") instanceof String domain) {
            signIn = Optional.of(new StaffSignInSettings(text(m.get("provider"), "oidc"), domain.toLowerCase(),
                    issuer, text(m.get("audience"), "ugainsurance-api"), text(m.get("clientId"), null),
                    !Boolean.FALSE.equals(m.get("requireSecondFactor"))));
        }
        return new InsurerInfo(insurer.getId(), insurer.getCode(), insurer.getName(), modules, signIn,
                text(settings.get("privacyNoticeVersion"), DEFAULT_NOTICE_VERSION),
                text(settings.get("privacyNoticeChanges"), null));
    }

    private static String text(Object value, String fallback) {
        return value instanceof String s && !s.isBlank() ? s : fallback;
    }
}
