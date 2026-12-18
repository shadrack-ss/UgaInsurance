package ug.ugainsurance.claims.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.locationtech.jts.geom.Point;

@Entity
@Table(name = "claims")
public class Claim {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "policy_id", nullable = false)
    private UUID policyId;

    @NotNull
    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "assigned_to")
    private UUID assignedToId;

    @NotNull
    @Column(name = "claim_no", nullable = false, length = Integer.MAX_VALUE)
    private String claimNo;

    @NotNull
    @Column(name = "client_draft_id", nullable = false, length = Integer.MAX_VALUE)
    private String clientDraftId;

    @NotNull
    @Column(name = "type", nullable = false, length = Integer.MAX_VALUE)
    private String type;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "reported";

    @NotNull
    @Column(name = "incident_at", nullable = false)
    private OffsetDateTime incidentAt;

    @Column(name = "location", columnDefinition = "geography")
    private Point location;

    @NotNull
    @Column(name = "description", nullable = false, length = Integer.MAX_VALUE)
    private String description;

    @Column(name = "amount_claimed_ugx")
    private Long amountClaimedUgx;

    @Column(name = "amount_approved_ugx")
    private Long amountApprovedUgx;

    @Column(name = "excess_applied_ugx")
    private Long excessAppliedUgx;

    @Column(name = "decision_clause", length = Integer.MAX_VALUE)
    private String decisionClause;

    @Column(name = "decision_reason", length = Integer.MAX_VALUE)
    private String decisionReason;

    @NotNull
    @Column(name = "deadline", nullable = false)
    private LocalDate deadline;

    @NotNull
    @Column(name = "late", nullable = false)
    private Boolean late = false;

    @NotNull
    @Column(name = "reported_at", nullable = false)
    private OffsetDateTime reportedAt = OffsetDateTime.now();

    @NotNull
    @Column(name = "stage_entered_at", nullable = false)
    private OffsetDateTime stageEnteredAt = OffsetDateTime.now();

    @Column(name = "target_due_at")
    private OffsetDateTime targetDueAt;

    @Column(name = "docs_request_note", length = Integer.MAX_VALUE)
    private String docsRequestNote;

    @Column(name = "docs_due_at")
    private OffsetDateTime docsDueAt;

    @NotNull
    @Column(name = "clock_paused_seconds", nullable = false)
    private Long clockPausedSeconds = 0L;

    @Column(name = "overdue_reason", length = Integer.MAX_VALUE)
    private String overdueReason;

    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

    @Column(name = "paid_at")
    private OffsetDateTime paidAt;

    @Column(name = "review_requested_at")
    private OffsetDateTime reviewRequestedAt;

    @Column(name = "closed_at")
    private OffsetDateTime closedAt;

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

    public UUID getPolicyId() {
        return policyId;
    }

    public void setPolicyId(UUID policyId) {
        this.policyId = policyId;
    }

    public UUID getClientId() {
        return clientId;
    }

    public void setClientId(UUID clientId) {
        this.clientId = clientId;
    }

    public UUID getAssignedToId() {
        return assignedToId;
    }

    public void setAssignedToId(UUID assignedToId) {
        this.assignedToId = assignedToId;
    }

    public String getClaimNo() {
        return claimNo;
    }

    public void setClaimNo(String claimNo) {
        this.claimNo = claimNo;
    }

    public String getClientDraftId() {
        return clientDraftId;
    }

    public void setClientDraftId(String clientDraftId) {
        this.clientDraftId = clientDraftId;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public OffsetDateTime getIncidentAt() {
        return incidentAt;
    }

    public void setIncidentAt(OffsetDateTime incidentAt) {
        this.incidentAt = incidentAt;
    }

    public Point getLocation() {
        return location;
    }

    public void setLocation(Point location) {
        this.location = location;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Long getAmountClaimedUgx() {
        return amountClaimedUgx;
    }

    public void setAmountClaimedUgx(Long amountClaimedUgx) {
        this.amountClaimedUgx = amountClaimedUgx;
    }

    public Long getAmountApprovedUgx() {
        return amountApprovedUgx;
    }

    public void setAmountApprovedUgx(Long amountApprovedUgx) {
        this.amountApprovedUgx = amountApprovedUgx;
    }

    public Long getExcessAppliedUgx() {
        return excessAppliedUgx;
    }

    public void setExcessAppliedUgx(Long excessAppliedUgx) {
        this.excessAppliedUgx = excessAppliedUgx;
    }

    public String getDecisionClause() {
        return decisionClause;
    }

    public void setDecisionClause(String decisionClause) {
        this.decisionClause = decisionClause;
    }

    public String getDecisionReason() {
        return decisionReason;
    }

    public void setDecisionReason(String decisionReason) {
        this.decisionReason = decisionReason;
    }

    public LocalDate getDeadline() {
        return deadline;
    }

    public void setDeadline(LocalDate deadline) {
        this.deadline = deadline;
    }

    public Boolean getLate() {
        return late;
    }

    public void setLate(Boolean late) {
        this.late = late;
    }

    public OffsetDateTime getReportedAt() {
        return reportedAt;
    }

    public void setReportedAt(OffsetDateTime reportedAt) {
        this.reportedAt = reportedAt;
    }

    public OffsetDateTime getStageEnteredAt() {
        return stageEnteredAt;
    }

    public void setStageEnteredAt(OffsetDateTime stageEnteredAt) {
        this.stageEnteredAt = stageEnteredAt;
    }

    public OffsetDateTime getTargetDueAt() {
        return targetDueAt;
    }

    public void setTargetDueAt(OffsetDateTime targetDueAt) {
        this.targetDueAt = targetDueAt;
    }

    public String getDocsRequestNote() {
        return docsRequestNote;
    }

    public void setDocsRequestNote(String docsRequestNote) {
        this.docsRequestNote = docsRequestNote;
    }

    public OffsetDateTime getDocsDueAt() {
        return docsDueAt;
    }

    public void setDocsDueAt(OffsetDateTime docsDueAt) {
        this.docsDueAt = docsDueAt;
    }

    public Long getClockPausedSeconds() {
        return clockPausedSeconds;
    }

    public void setClockPausedSeconds(Long clockPausedSeconds) {
        this.clockPausedSeconds = clockPausedSeconds;
    }

    public String getOverdueReason() {
        return overdueReason;
    }

    public void setOverdueReason(String overdueReason) {
        this.overdueReason = overdueReason;
    }

    public OffsetDateTime getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(OffsetDateTime decidedAt) {
        this.decidedAt = decidedAt;
    }

    public OffsetDateTime getPaidAt() {
        return paidAt;
    }

    public void setPaidAt(OffsetDateTime paidAt) {
        this.paidAt = paidAt;
    }

    public OffsetDateTime getReviewRequestedAt() {
        return reviewRequestedAt;
    }

    public void setReviewRequestedAt(OffsetDateTime reviewRequestedAt) {
        this.reviewRequestedAt = reviewRequestedAt;
    }

    public OffsetDateTime getClosedAt() {
        return closedAt;
    }

    public void setClosedAt(OffsetDateTime closedAt) {
        this.closedAt = closedAt;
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
}
