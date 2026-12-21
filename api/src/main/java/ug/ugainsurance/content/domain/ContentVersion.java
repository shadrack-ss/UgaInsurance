package ug.ugainsurance.content.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code content_versions}: one version of a product's plain-language content in one language.
 * Draft -> In review -> Approved -> Published -> Retired; a published version is never edited.
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the content services; the table's checks and triggers (V3)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "content_versions")
public class ContentVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @NotNull
    @Column(name = "language", nullable = false, length = Integer.MAX_VALUE)
    private String language = "en";

    @NotNull
    @Column(name = "version_no", nullable = false)
    private Integer versionNo;

    @NotNull
    @Column(name = "title", nullable = false, length = Integer.MAX_VALUE)
    private String title;

    @Column(name = "policy_wording", length = Integer.MAX_VALUE)
    private String policyWording;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "three_points", nullable = false)
    private List<String> threePoints = new ArrayList<>();

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "draft";

    @NotNull
    @Column(name = "created_by", nullable = false)
    private UUID createdById;

    @Column(name = "submitted_by")
    private UUID submittedById;

    @Column(name = "submitted_at")
    private OffsetDateTime submittedAt;

    @Column(name = "approved_by")
    private UUID approvedById;

    @Column(name = "approved_at")
    private OffsetDateTime approvedAt;

    @Column(name = "published_at")
    private OffsetDateTime publishedAt;

    @Column(name = "retired_at")
    private OffsetDateTime retiredAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @Column(name = "review_note", length = Integer.MAX_VALUE)
    private String reviewNote;

    @Column(name = "sent_back_by")
    private UUID sentBackById;

    @Column(name = "sent_back_at")
    private OffsetDateTime sentBackAt;

    @Column(name = "publish_at")
    private OffsetDateTime publishAt;

    @Column(name = "plain_language_reviewed_by")
    private UUID plainLanguageReviewedById;

    @Column(name = "plain_language_reviewed_at")
    private OffsetDateTime plainLanguageReviewedAt;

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

    public Product getProduct() {
        return product;
    }

    public void setProduct(Product product) {
        this.product = product;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public Integer getVersionNo() {
        return versionNo;
    }

    public void setVersionNo(Integer versionNo) {
        this.versionNo = versionNo;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getPolicyWording() {
        return policyWording;
    }

    public void setPolicyWording(String policyWording) {
        this.policyWording = policyWording;
    }

    public List<String> getThreePoints() {
        return threePoints;
    }

    public void setThreePoints(List<String> threePoints) {
        this.threePoints = threePoints;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public UUID getCreatedById() {
        return createdById;
    }

    public void setCreatedById(UUID createdById) {
        this.createdById = createdById;
    }

    public UUID getSubmittedById() {
        return submittedById;
    }

    public void setSubmittedById(UUID submittedById) {
        this.submittedById = submittedById;
    }

    public OffsetDateTime getSubmittedAt() {
        return submittedAt;
    }

    public void setSubmittedAt(OffsetDateTime submittedAt) {
        this.submittedAt = submittedAt;
    }

    public UUID getApprovedById() {
        return approvedById;
    }

    public void setApprovedById(UUID approvedById) {
        this.approvedById = approvedById;
    }

    public OffsetDateTime getApprovedAt() {
        return approvedAt;
    }

    public void setApprovedAt(OffsetDateTime approvedAt) {
        this.approvedAt = approvedAt;
    }

    public OffsetDateTime getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(OffsetDateTime publishedAt) {
        this.publishedAt = publishedAt;
    }

    public OffsetDateTime getRetiredAt() {
        return retiredAt;
    }

    public void setRetiredAt(OffsetDateTime retiredAt) {
        this.retiredAt = retiredAt;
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
    public String getReviewNote() {
        return reviewNote;
    }

    public void setReviewNote(String reviewNote) {
        this.reviewNote = reviewNote;
    }

    public UUID getSentBackById() {
        return sentBackById;
    }

    public void setSentBackById(UUID sentBackById) {
        this.sentBackById = sentBackById;
    }

    public OffsetDateTime getSentBackAt() {
        return sentBackAt;
    }

    public void setSentBackAt(OffsetDateTime sentBackAt) {
        this.sentBackAt = sentBackAt;
    }

    public OffsetDateTime getPublishAt() {
        return publishAt;
    }

    public void setPublishAt(OffsetDateTime publishAt) {
        this.publishAt = publishAt;
    }
    public UUID getPlainLanguageReviewedById() {
        return plainLanguageReviewedById;
    }

    public void setPlainLanguageReviewedById(UUID plainLanguageReviewedById) {
        this.plainLanguageReviewedById = plainLanguageReviewedById;
    }

    public OffsetDateTime getPlainLanguageReviewedAt() {
        return plainLanguageReviewedAt;
    }

    public void setPlainLanguageReviewedAt(OffsetDateTime plainLanguageReviewedAt) {
        this.plainLanguageReviewedAt = plainLanguageReviewedAt;
    }
}
