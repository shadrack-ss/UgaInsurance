package ug.ugainsurance.content.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;

/** A term found in both a "covered" and a "not covered" card of one version (FR-S-08). */
@Entity
@Table(name = "content_flags")
public class ContentFlag {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "version_id", nullable = false)
    private ContentVersion version;

    @NotNull
    @Column(name = "term", nullable = false, length = Integer.MAX_VALUE)
    private String term;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "covered_card_id", nullable = false)
    private Card coveredCard;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "not_covered_card_id", nullable = false)
    private Card notCoveredCard;

    @NotNull
    @Column(name = "status", nullable = false, length = Integer.MAX_VALUE)
    private String status = "open";

    @Column(name = "resolution", length = Integer.MAX_VALUE)
    private String resolution;

    @Column(name = "note", length = Integer.MAX_VALUE)
    private String note;

    @Column(name = "resolved_by")
    private UUID resolvedById;

    @Column(name = "resolved_at")
    private OffsetDateTime resolvedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    public UUID getId() { return id; }
    public UUID getInsurerId() { return insurerId; }
    public void setInsurerId(UUID insurerId) { this.insurerId = insurerId; }
    public ContentVersion getVersion() { return version; }
    public void setVersion(ContentVersion version) { this.version = version; }
    public String getTerm() { return term; }
    public void setTerm(String term) { this.term = term; }
    public Card getCoveredCard() { return coveredCard; }
    public void setCoveredCard(Card coveredCard) { this.coveredCard = coveredCard; }
    public Card getNotCoveredCard() { return notCoveredCard; }
    public void setNotCoveredCard(Card notCoveredCard) { this.notCoveredCard = notCoveredCard; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getResolution() { return resolution; }
    public void setResolution(String resolution) { this.resolution = resolution; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public UUID getResolvedById() { return resolvedById; }
    public void setResolvedById(UUID resolvedById) { this.resolvedById = resolvedById; }
    public OffsetDateTime getResolvedAt() { return resolvedAt; }
    public void setResolvedAt(OffsetDateTime resolvedAt) { this.resolvedAt = resolvedAt; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
