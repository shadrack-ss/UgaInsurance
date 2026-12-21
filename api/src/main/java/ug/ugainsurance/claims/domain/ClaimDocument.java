package ug.ugainsurance.claims.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.locationtech.jts.geom.Point;

/**
 * One row of {@code claim_documents}: photos and documents on a claim, with time, GPS and hash (FR-C-03).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the claims services; the table's checks and triggers (V6)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "claim_documents")
public class ClaimDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false)
    private Claim claim;

    @NotNull
    @Column(name = "file_id", nullable = false)
    private UUID fileId;

    @NotNull
    @Column(name = "kind", nullable = false, length = Integer.MAX_VALUE)
    private String kind;

    @Column(name = "gps", columnDefinition = "geography")
    private Point gps;

    @Column(name = "taken_at")
    private OffsetDateTime takenAt;

    @Column(name = "hash", length = Integer.MAX_VALUE)
    private String hash;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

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

    public Claim getClaim() {
        return claim;
    }

    public void setClaim(Claim claim) {
        this.claim = claim;
    }

    public UUID getFileId() {
        return fileId;
    }

    public void setFileId(UUID fileId) {
        this.fileId = fileId;
    }

    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public Point getGps() {
        return gps;
    }

    public void setGps(Point gps) {
        this.gps = gps;
    }

    public OffsetDateTime getTakenAt() {
        return takenAt;
    }

    public void setTakenAt(OffsetDateTime takenAt) {
        this.takenAt = takenAt;
    }

    public String getHash() {
        return hash;
    }

    public void setHash(String hash) {
        this.hash = hash;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
    @NotNull
    @Column(name = "is_health", nullable = false)
    private Boolean isHealth = false;

    @Column(name = "requirement_key", length = Integer.MAX_VALUE)
    private String requirementKey;

    @Column(name = "uploaded_by_staff")
    private UUID uploadedByStaffId;

    public Boolean getIsHealth() { return isHealth; }
    public void setIsHealth(Boolean v) { this.isHealth = v; }
    public String getRequirementKey() { return requirementKey; }
    public void setRequirementKey(String v) { this.requirementKey = v; }
    public UUID getUploadedByStaffId() { return uploadedByStaffId; }
    public void setUploadedByStaffId(UUID v) { this.uploadedByStaffId = v; }
}
