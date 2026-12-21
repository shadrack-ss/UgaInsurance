package ug.ugainsurance.content.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code products}: one insurance product an insurer sells, with the rules that FR-S-10 manages
 * from the dashboard.
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the content services; the table's checks and triggers (V3)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "products")
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "code", nullable = false, length = Integer.MAX_VALUE)
    private String code;

    @NotNull
    @Column(name = "name", nullable = false, length = Integer.MAX_VALUE)
    private String name;

    @NotNull
    @Column(name = "category", nullable = false, length = Integer.MAX_VALUE)
    private String category;

    @NotNull
    @Column(name = "business_class", nullable = false, length = Integer.MAX_VALUE)
    private String businessClass;

    @NotNull
    @Column(name = "claim_notice_days", nullable = false)
    private Integer claimNoticeDays;

    @NotNull
    @Column(name = "requires_national_id", nullable = false)
    private Boolean requiresNationalId = false;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payment_frequencies", nullable = false)
    private List<Map<String, Object>> paymentFrequencies = new ArrayList<>();

    @NotNull
    @Column(name = "grace_days", nullable = false)
    private Integer graceDays = 30;

    @NotNull
    @Column(name = "pause_days", nullable = false)
    private Integer pauseDays = 30;

    @NotNull
    @Column(name = "cancel_after_days", nullable = false)
    private Integer cancelAfterDays = 90;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "waiting_periods", nullable = false)
    private List<Map<String, Object>> waitingPeriods = new ArrayList<>();

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "claim_types", nullable = false)
    private List<Map<String, Object>> claimTypes = new ArrayList<>();

    @NotNull
    @Column(name = "active", nullable = false)
    private Boolean active = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @Column(name = "summary", length = Integer.MAX_VALUE)
    private String summary;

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

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public String getBusinessClass() {
        return businessClass;
    }

    public void setBusinessClass(String businessClass) {
        this.businessClass = businessClass;
    }

    public Integer getClaimNoticeDays() {
        return claimNoticeDays;
    }

    public void setClaimNoticeDays(Integer claimNoticeDays) {
        this.claimNoticeDays = claimNoticeDays;
    }

    public Boolean getRequiresNationalId() {
        return requiresNationalId;
    }

    public void setRequiresNationalId(Boolean requiresNationalId) {
        this.requiresNationalId = requiresNationalId;
    }

    public List<Map<String, Object>> getPaymentFrequencies() {
        return paymentFrequencies;
    }

    public void setPaymentFrequencies(List<Map<String, Object>> paymentFrequencies) {
        this.paymentFrequencies = paymentFrequencies;
    }

    public Integer getGraceDays() {
        return graceDays;
    }

    public void setGraceDays(Integer graceDays) {
        this.graceDays = graceDays;
    }

    public Integer getPauseDays() {
        return pauseDays;
    }

    public void setPauseDays(Integer pauseDays) {
        this.pauseDays = pauseDays;
    }

    public Integer getCancelAfterDays() {
        return cancelAfterDays;
    }

    public void setCancelAfterDays(Integer cancelAfterDays) {
        this.cancelAfterDays = cancelAfterDays;
    }

    public List<Map<String, Object>> getWaitingPeriods() {
        return waitingPeriods;
    }

    public void setWaitingPeriods(List<Map<String, Object>> waitingPeriods) {
        this.waitingPeriods = waitingPeriods;
    }

    public List<Map<String, Object>> getClaimTypes() {
        return claimTypes;
    }

    public void setClaimTypes(List<Map<String, Object>> claimTypes) {
        this.claimTypes = claimTypes;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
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
    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    
    @Column(name = "beneficiaries")
    private String beneficiaries = "none";

    public String getBeneficiaries() {
        return beneficiaries;
    }

    public void setBeneficiaries(String beneficiaries) {
        this.beneficiaries = beneficiaries;
    }
}
