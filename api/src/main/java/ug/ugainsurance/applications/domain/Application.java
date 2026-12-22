package ug.ugainsurance.applications.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code applications}: A client's request for cover (12 states, SDD 3.2.2). The answers are not
 * the contract; the quote is.
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the applications services; the table's checks and triggers (see the
 * migrations) hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "applications")
public class Application {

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

    @NotNull
    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "content_version_id")
    private UUID contentVersionId;

    @Column(name = "assigned_to")
    private UUID assignedToId;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "answers", nullable = false)
    private Map<String, Object> answers = new HashMap<>();

    @Column(name = "health_answers_enc")
    private byte[] healthAnswersEnc;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "draft";

    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;

    @Column(name = "info_request_note", length = Integer.MAX_VALUE)
    private String infoRequestNote;

    @Column(name = "info_requested_at")
    private OffsetDateTime infoRequestedAt;

    @Column(name = "info_due_at")
    private OffsetDateTime infoDueAt;

    @NotNull
    @Column(name = "clock_paused_seconds", nullable = false)
    private Long clockPausedSeconds = 0L;

    @Column(name = "decision_reason", length = Integer.MAX_VALUE)
    private String decisionReason;

    @Column(name = "decline_guideline", length = Integer.MAX_VALUE)
    private String declineGuideline;

    @Column(name = "reapply_after")
    private LocalDate reapplyAfter;

    @Column(name = "withdrawn_at")
    private OffsetDateTime withdrawnAt;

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

    public UUID getProductId() {
        return productId;
    }

    public void setProductId(UUID productId) {
        this.productId = productId;
    }

    public UUID getContentVersionId() {
        return contentVersionId;
    }

    public void setContentVersionId(UUID contentVersionId) {
        this.contentVersionId = contentVersionId;
    }

    public UUID getAssignedToId() {
        return assignedToId;
    }

    public void setAssignedToId(UUID assignedToId) {
        this.assignedToId = assignedToId;
    }

    public Map<String, Object> getAnswers() {
        return answers;
    }

    public void setAnswers(Map<String, Object> answers) {
        this.answers = answers;
    }

    public byte[] getHealthAnswersEnc() {
        return healthAnswersEnc;
    }

    public void setHealthAnswersEnc(byte[] healthAnswersEnc) {
        this.healthAnswersEnc = healthAnswersEnc;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public OffsetDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(OffsetDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public String getInfoRequestNote() {
        return infoRequestNote;
    }

    public void setInfoRequestNote(String infoRequestNote) {
        this.infoRequestNote = infoRequestNote;
    }

    public OffsetDateTime getInfoRequestedAt() {
        return infoRequestedAt;
    }

    public void setInfoRequestedAt(OffsetDateTime infoRequestedAt) {
        this.infoRequestedAt = infoRequestedAt;
    }

    public OffsetDateTime getInfoDueAt() {
        return infoDueAt;
    }

    public void setInfoDueAt(OffsetDateTime infoDueAt) {
        this.infoDueAt = infoDueAt;
    }

    public Long getClockPausedSeconds() {
        return clockPausedSeconds;
    }

    public void setClockPausedSeconds(Long clockPausedSeconds) {
        this.clockPausedSeconds = clockPausedSeconds;
    }

    public String getDecisionReason() {
        return decisionReason;
    }

    public void setDecisionReason(String decisionReason) {
        this.decisionReason = decisionReason;
    }

    public String getDeclineGuideline() {
        return declineGuideline;
    }

    public void setDeclineGuideline(String declineGuideline) {
        this.declineGuideline = declineGuideline;
    }

    public LocalDate getReapplyAfter() {
        return reapplyAfter;
    }

    public void setReapplyAfter(LocalDate reapplyAfter) {
        this.reapplyAfter = reapplyAfter;
    }

    public OffsetDateTime getWithdrawnAt() {
        return withdrawnAt;
    }

    public void setWithdrawnAt(OffsetDateTime withdrawnAt) {
        this.withdrawnAt = withdrawnAt;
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

    @org.hibernate.annotations.Generated(event = org.hibernate.generator.EventType.INSERT)
    @Column(name = "number", insertable = false, updatable = false)
    private String number;

    
    @Column(name = "has_health")
    private Boolean hasHealth = false;

    
    @Column(name = "decline_proposed_by")
    private UUID declineProposedById;

    
    @Column(name = "decline_approval_id")
    private UUID declineApprovalId;

    
    @Column(name = "info_reply_note")
    private String infoReplyNote;

    
    @Column(name = "info_replied_at")
    private OffsetDateTime infoRepliedAt;

    
    @Column(name = "declared_at")
    private OffsetDateTime declaredAt;

    
    @Column(name = "decided_at")
    private OffsetDateTime decidedAt;

    public String getNumber() {
        return number;
    }

    public void setNumber(String number) {
        this.number = number;
    }

    public Boolean getHasHealth() {
        return hasHealth;
    }

    public void setHasHealth(Boolean hasHealth) {
        this.hasHealth = hasHealth;
    }

    public UUID getDeclineProposedById() {
        return declineProposedById;
    }

    public void setDeclineProposedById(UUID declineProposedById) {
        this.declineProposedById = declineProposedById;
    }

    public UUID getDeclineApprovalId() {
        return declineApprovalId;
    }

    public void setDeclineApprovalId(UUID declineApprovalId) {
        this.declineApprovalId = declineApprovalId;
    }

    public String getInfoReplyNote() {
        return infoReplyNote;
    }

    public void setInfoReplyNote(String infoReplyNote) {
        this.infoReplyNote = infoReplyNote;
    }

    public OffsetDateTime getInfoRepliedAt() {
        return infoRepliedAt;
    }

    public void setInfoRepliedAt(OffsetDateTime infoRepliedAt) {
        this.infoRepliedAt = infoRepliedAt;
    }

    public OffsetDateTime getDeclaredAt() {
        return declaredAt;
    }

    public void setDeclaredAt(OffsetDateTime declaredAt) {
        this.declaredAt = declaredAt;
    }

    public OffsetDateTime getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(OffsetDateTime decidedAt) {
        this.decidedAt = decidedAt;
    }

    @Column(name = "renews_policy_id")
    private UUID renewsPolicyId;

    public UUID getRenewsPolicyId() {
        return renewsPolicyId;
    }

    public void setRenewsPolicyId(UUID renewsPolicyId) {
        this.renewsPolicyId = renewsPolicyId;
    }
}
