package ug.ugainsurance.audit.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code audit_events}: append-only audit log of every staff and system action on client data. Each
 * row stores the hash of the previous row, so a later change breaks the chain (SDD 5.2.4).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * Rows are never changed once written: the database refuses an update or delete. The rules for this record
 * live in the audit services; the table's checks and triggers (V7) hold the line if a service
 * ever gets one wrong.
 */
@Entity
@Immutable
@Table(name = "audit_events")
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    // Filled by the database (identity column); read it back with a fresh query when needed
    @Column(name = "seq", insertable = false, updatable = false)
    private Long seq;

    @NotNull
    @Column(name = "actor_type", nullable = false, length = Integer.MAX_VALUE)
    private String actorType;

    @Column(name = "actor_id")
    private UUID actorId;

    @Column(name = "role", length = Integer.MAX_VALUE)
    private String role;

    @NotNull
    @Column(name = "action", nullable = false, length = Integer.MAX_VALUE)
    private String action;

    @NotNull
    @Column(name = "entity", nullable = false, length = Integer.MAX_VALUE)
    private String entity;

    @Column(name = "entity_id")
    private UUID entityId;

    @Column(name = "device", length = Integer.MAX_VALUE)
    private String device;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "details")
    private Map<String, Object> details;

    @NotNull
    @Column(name = "at", nullable = false)
    private OffsetDateTime at = OffsetDateTime.now();

    @Column(name = "prev_hash", length = Integer.MAX_VALUE)
    private String prevHash;

    @NotNull
    @Column(name = "hash", nullable = false, length = Integer.MAX_VALUE)
    private String hash;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public UUID getInsurerId() {
        return insurerId;
    }

    public void setInsurerId(UUID insurerId) {
        this.insurerId = insurerId;
    }

    public Long getSeq() {
        return seq;
    }

    public String getActorType() {
        return actorType;
    }

    public void setActorType(String actorType) {
        this.actorType = actorType;
    }

    public UUID getActorId() {
        return actorId;
    }

    public void setActorId(UUID actorId) {
        this.actorId = actorId;
    }

    public String getRole() {
        return role;
    }

    public void setRole(String role) {
        this.role = role;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getEntity() {
        return entity;
    }

    public void setEntity(String entity) {
        this.entity = entity;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public void setEntityId(UUID entityId) {
        this.entityId = entityId;
    }

    public String getDevice() {
        return device;
    }

    public void setDevice(String device) {
        this.device = device;
    }

    public Map<String, Object> getDetails() {
        return details;
    }

    public void setDetails(Map<String, Object> details) {
        this.details = details;
    }

    public OffsetDateTime getAt() {
        return at;
    }

    public void setAt(OffsetDateTime at) {
        this.at = at;
    }

    public String getPrevHash() {
        return prevHash;
    }

    public void setPrevHash(String prevHash) {
        this.prevHash = prevHash;
    }

    public String getHash() {
        return hash;
    }

    public void setHash(String hash) {
        this.hash = hash;
    }
}
