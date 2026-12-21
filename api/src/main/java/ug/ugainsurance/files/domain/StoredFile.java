package ug.ugainsurance.files.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/**
 * One row of {@code files}: metadata for a stored file; the bytes are in object storage (SDD 3.1.1).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the files services; the table's checks and triggers (V4)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "files")
public class StoredFile {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "storage_key", nullable = false, length = Integer.MAX_VALUE)
    private String storageKey;

    @NotNull
    @Column(name = "content_type", nullable = false, length = Integer.MAX_VALUE)
    private String contentType;

    @NotNull
    @Column(name = "size_bytes", nullable = false)
    private Long sizeBytes;

    @Column(name = "sha256", length = Integer.MAX_VALUE)
    private String sha256;

    @NotNull
    @Column(name = "scan_status", nullable = false, length = Integer.MAX_VALUE)
    private String scanStatus = "pending";

    @Column(name = "uploaded_by_client")
    private UUID uploadedByClientId;

    @Column(name = "uploaded_by_staff")
    private UUID uploadedByStaffId;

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

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }

    public Long getSizeBytes() {
        return sizeBytes;
    }

    public void setSizeBytes(Long sizeBytes) {
        this.sizeBytes = sizeBytes;
    }

    public String getSha256() {
        return sha256;
    }

    public void setSha256(String sha256) {
        this.sha256 = sha256;
    }

    public String getScanStatus() {
        return scanStatus;
    }

    public void setScanStatus(String scanStatus) {
        this.scanStatus = scanStatus;
    }

    public UUID getUploadedByClientId() {
        return uploadedByClientId;
    }

    public void setUploadedByClientId(UUID uploadedByClientId) {
        this.uploadedByClientId = uploadedByClientId;
    }

    public UUID getUploadedByStaffId() {
        return uploadedByStaffId;
    }

    public void setUploadedByStaffId(UUID uploadedByStaffId) {
        this.uploadedByStaffId = uploadedByStaffId;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
