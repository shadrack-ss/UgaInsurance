package ug.ugainsurance.applications.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code quotes}: the underwriter's offer. Every quote is issued by an underwriter; a signed quote
 * is frozen (FR-P-04, FR-P-06).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the applications services; the table's checks and triggers (see the
 * migrations) hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "quotes")
public class Quote {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "application_id", nullable = false)
    private Application application;

    @NotNull
    @Column(name = "issued_by", nullable = false)
    private UUID issuedById;

    @NotNull
    @Column(name = "premium_ugx", nullable = false)
    private Long premiumUgx;

    @NotNull
    @Column(name = "insured_summary", nullable = false, length = Integer.MAX_VALUE)
    private String insuredSummary;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "terms", nullable = false)
    private Map<String, Object> terms;

    @NotNull
    @Column(name = "sum_insured_ugx", nullable = false)
    private Long sumInsuredUgx;

    @NotNull
    @Column(name = "excess_ugx", nullable = false)
    private Long excessUgx;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "frequency_options", nullable = false)
    private List<Map<String, Object>> frequencyOptions;

    @NotNull
    @Column(name = "cover_start", nullable = false)
    private LocalDate coverStart;

    @NotNull
    @Column(name = "valid_until", nullable = false)
    private LocalDate validUntil;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "issued";

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "superseded_by")
    private Quote supersededBy;

    @Column(name = "signed_at")
    private OffsetDateTime signedAt;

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

    public Application getApplication() {
        return application;
    }

    public void setApplication(Application application) {
        this.application = application;
    }

    public UUID getIssuedById() {
        return issuedById;
    }

    public void setIssuedById(UUID issuedById) {
        this.issuedById = issuedById;
    }

    public Long getPremiumUgx() {
        return premiumUgx;
    }

    public void setPremiumUgx(Long premiumUgx) {
        this.premiumUgx = premiumUgx;
    }

    public String getInsuredSummary() {
        return insuredSummary;
    }

    public void setInsuredSummary(String insuredSummary) {
        this.insuredSummary = insuredSummary;
    }

    public Map<String, Object> getTerms() {
        return terms;
    }

    public void setTerms(Map<String, Object> terms) {
        this.terms = terms;
    }

    public Long getSumInsuredUgx() {
        return sumInsuredUgx;
    }

    public void setSumInsuredUgx(Long sumInsuredUgx) {
        this.sumInsuredUgx = sumInsuredUgx;
    }

    public Long getExcessUgx() {
        return excessUgx;
    }

    public void setExcessUgx(Long excessUgx) {
        this.excessUgx = excessUgx;
    }

    public List<Map<String, Object>> getFrequencyOptions() {
        return frequencyOptions;
    }

    public void setFrequencyOptions(List<Map<String, Object>> frequencyOptions) {
        this.frequencyOptions = frequencyOptions;
    }

    public LocalDate getCoverStart() {
        return coverStart;
    }

    public void setCoverStart(LocalDate coverStart) {
        this.coverStart = coverStart;
    }

    public LocalDate getValidUntil() {
        return validUntil;
    }

    public void setValidUntil(LocalDate validUntil) {
        this.validUntil = validUntil;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Quote getSupersededBy() {
        return supersededBy;
    }

    public void setSupersededBy(Quote supersededBy) {
        this.supersededBy = supersededBy;
    }

    public OffsetDateTime getSignedAt() {
        return signedAt;
    }

    public void setSignedAt(OffsetDateTime signedAt) {
        this.signedAt = signedAt;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Column(name = "renewal_note", length = Integer.MAX_VALUE)
    private String renewalNote;

    public String getRenewalNote() {
        return renewalNote;
    }

    public void setRenewalNote(String renewalNote) {
        this.renewalNote = renewalNote;
    }
}
