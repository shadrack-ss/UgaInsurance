package ug.ugainsurance.configuration;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ug.ugainsurance.configuration.domain.ConfigVersion;
import ug.ugainsurance.configuration.infrastructure.ConfigVersionRepository;
import ug.ugainsurance.shared.tenant.InsurerContext;
import ug.ugainsurance.shared.web.ApiException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Versioned changes to what clients see (SRS FR-S-10): each change is a config_version with the
 * whole new value, approved by compliance and applied from a publish date. The module that owns
 * the setting proposes the change and applies it; this service keeps the versions and their state.
 */
@Service
public class ConfigChanges {

    public record Change(UUID id, UUID insurerId, String kind, UUID entityId, int version, Map<String, Object> payload,
                         String status, UUID approvalId, OffsetDateTime activeFrom, UUID createdBy,
                         OffsetDateTime createdAt, OffsetDateTime publishedAt) {
    }

    private static final List<String> OPEN = List.of("draft", "pending_approval", "approved");

    private final ConfigVersionRepository versions;

    public ConfigChanges(ConfigVersionRepository versions) {
        this.versions = versions;
    }

    /** A new version waiting for approval; one open change per setting at a time. */
    @Transactional
    public Change propose(String kind, UUID entityId, Map<String, Object> payload, OffsetDateTime activeFrom, UUID createdBy) {
        UUID insurer = InsurerContext.require();
        if (open(kind, entityId).isPresent()) {
            throw ApiException.conflict("change_pending", "A change to this is already waiting for approval");
        }
        ConfigVersion v = new ConfigVersion();
        v.setInsurerId(insurer);
        v.setKind(kind);
        v.setEntityId(entityId);
        v.setVersion(versions.maxVersion(insurer, kind, entityId) + 1);
        v.setPayload(payload);
        v.setStatus("pending_approval");
        v.setActiveFrom(activeFrom);
        v.setCreatedById(createdBy);
        try {
            versions.saveAndFlush(v);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("change_pending", "A change to this is already waiting for approval");
        }
        return view(v);
    }

    @Transactional
    public void attachApproval(UUID changeId, UUID approvalId) {
        get(changeId).setApprovalId(approvalId);
    }

    @Transactional
    public Change approve(UUID changeId) {
        ConfigVersion v = pending(changeId);
        v.setStatus("approved");
        return view(v);
    }

    @Transactional
    public Change reject(UUID changeId) {
        ConfigVersion v = pending(changeId);
        v.setStatus("rejected");
        return view(v);
    }

    @Transactional
    public Change markPublished(UUID changeId) {
        ConfigVersion v = get(changeId);
        v.setStatus("published");
        v.setPublishedAt(OffsetDateTime.now());
        return view(v);
    }

    @Transactional(readOnly = true)
    public Optional<Change> open(String kind, UUID entityId) {
        return versions.findFirstByInsurerIdAndKindAndEntityIdAndStatusInOrderByVersionDesc(
                InsurerContext.require(), kind, entityId, OPEN).map(ConfigChanges::view);
    }

    @Transactional(readOnly = true)
    public Optional<Change> find(UUID changeId) {
        return versions.findById(changeId).filter(v -> v.getInsurerId().equals(InsurerContext.require())).map(ConfigChanges::view);
    }

    /** Approved changes whose publish date has come, across insurers (for the publishing job). */
    @Transactional(readOnly = true)
    public List<Change> due() {
        return versions.findByStatusAndActiveFromLessThanEqual("approved", OffsetDateTime.now()).stream().map(ConfigChanges::view).toList();
    }

    private ConfigVersion get(UUID id) {
        return versions.findById(id).filter(v -> v.getInsurerId().equals(InsurerContext.require()))
                .orElseThrow(() -> ApiException.notFound("change_not_found", "No such change"));
    }

    private ConfigVersion pending(UUID id) {
        ConfigVersion v = get(id);
        if (!"pending_approval".equals(v.getStatus())) {
            throw ApiException.conflict("already_decided", "This change has already been decided");
        }
        return v;
    }

    private static Change view(ConfigVersion v) {
        return new Change(v.getId(), v.getInsurerId(), v.getKind(), v.getEntityId(), v.getVersion(), v.getPayload(),
                v.getStatus(), v.getApprovalId(), v.getActiveFrom(), v.getCreatedById(), v.getCreatedAt(), v.getPublishedAt());
    }
}
