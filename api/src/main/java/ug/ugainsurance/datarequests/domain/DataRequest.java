package ug.ugainsurance.datarequests.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * One row of {@code data_request}: copy, correction and deletion requests, handled by the compliance officer
 * (FR-A-05, FR-S-13).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the privacy services; the table's checks and triggers (V7)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "data_request")
public class DataRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "handled_by")
    private UUID handledById;

    @NotNull
    @Column(name = "type", nullable = false, length = Integer.MAX_VALUE)
    private String type;

    @Column(name = "details", length = Integer.MAX_VALUE)
    private String details;

    @Column(name = "identity_checked_at")
    private OffsetDateTime identityCheckedAt;

    @NotNull
    @Column(name = "due_at", nullable = false)
    private LocalDate dueAt;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "received";

    @Column(name = "letter_body", length = Integer.MAX_VALUE)
    private String letterBody;

    @Column(name = "letter_sent_at")
    private OffsetDateTime letterSentAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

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

    public UUID getClientId() {
        return clientId;
    }

    public void setClientId(UUID clientId) {
        this.clientId = clientId;
    }

    public UUID getHandledById() {
        return handledById;
    }

    public void setHandledById(UUID handledById) {
        this.handledById = handledById;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDetails() {
        return details;
    }

    public void setDetails(String details) {
        this.details = details;
    }

    public OffsetDateTime getIdentityCheckedAt() {
        return identityCheckedAt;
    }

    public void setIdentityCheckedAt(OffsetDateTime identityCheckedAt) {
        this.identityCheckedAt = identityCheckedAt;
    }

    public LocalDate getDueAt() {
        return dueAt;
    }

    public void setDueAt(LocalDate dueAt) {
        this.dueAt = dueAt;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getLetterBody() {
        return letterBody;
    }

    public void setLetterBody(String letterBody) {
        this.letterBody = letterBody;
    }

    public OffsetDateTime getLetterSentAt() {
        return letterSentAt;
    }

    public void setLetterSentAt(OffsetDateTime letterSentAt) {
        this.letterSentAt = letterSentAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    @Column(name = "health", nullable = false)
    private boolean health;

    @Column(name = "routed_to_id")
    private UUID routedToId;

    @Column(name = "copy_enc")
    private byte[] copyEnc;

    @Column(name = "copy_ready_at")
    private OffsetDateTime copyReadyAt;

    @Column(name = "downloaded_at")
    private OffsetDateTime downloadedAt;

    public boolean isHealth() { return health; }
    public void setHealth(boolean v) { this.health = v; }
    public UUID getRoutedToId() { return routedToId; }
    public void setRoutedToId(UUID v) { this.routedToId = v; }
    public byte[] getCopyEnc() { return copyEnc; }
    public void setCopyEnc(byte[] v) { this.copyEnc = v; }
    public OffsetDateTime getCopyReadyAt() { return copyReadyAt; }
    public void setCopyReadyAt(OffsetDateTime v) { this.copyReadyAt = v; }
    public OffsetDateTime getDownloadedAt() { return downloadedAt; }
    public void setDownloadedAt(OffsetDateTime v) { this.downloadedAt = v; }
}
