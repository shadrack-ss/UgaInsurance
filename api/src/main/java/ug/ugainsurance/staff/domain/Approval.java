package ug.ugainsurance.staff.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One row of {@code approval}: A request that needs a second person; requester and approver must differ (SDD
 * 3.7.5 ii).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the staff services; the table's checks and triggers (V7)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "approval")
public class Approval {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "entity", nullable = false, length = Integer.MAX_VALUE)
    private String entity;

    @NotNull
    @Column(name = "entity_id", nullable = false)
    private UUID entityId;

    @NotNull
    @Column(name = "action", nullable = false, length = Integer.MAX_VALUE)
    private String action;

    @Column(name = "amount_ugx")
    private Long amountUgx;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "requested_by", nullable = false)
    private StaffUser requestedBy;

    @NotNull
    @Column(name = "request_reason", nullable = false, length = Integer.MAX_VALUE)
    private String requestReason;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "pending";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by")
    private StaffUser approvedBy;

    @Column(name = "decision_reason", length = Integer.MAX_VALUE)
    private String decisionReason;

    @NotNull
    @Column(name = "requested_at", nullable = false)
    private OffsetDateTime requestedAt = OffsetDateTime.now();

    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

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

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public Long getAmountUgx() {
        return amountUgx;
    }

    public void setAmountUgx(Long amountUgx) {
        this.amountUgx = amountUgx;
    }

    public StaffUser getRequestedBy() {
        return requestedBy;
    }

    public void setRequestedBy(StaffUser requestedBy) {
        this.requestedBy = requestedBy;
    }

    public String getRequestReason() {
        return requestReason;
    }

    public void setRequestReason(String requestReason) {
        this.requestReason = requestReason;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public StaffUser getApprovedBy() {
        return approvedBy;
    }

    public void setApprovedBy(StaffUser approvedBy) {
        this.approvedBy = approvedBy;
    }

    public String getDecisionReason() {
        return decisionReason;
    }

    public void setDecisionReason(String decisionReason) {
        this.decisionReason = decisionReason;
    }

    public OffsetDateTime getRequestedAt() {
        return requestedAt;
    }

    public void setRequestedAt(OffsetDateTime requestedAt) {
        this.requestedAt = requestedAt;
    }

    public OffsetDateTime getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(OffsetDateTime decidedAt) {
        this.decidedAt = decidedAt;
    }

    @Column(name = "payload")
    private String payload;

    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }
}
