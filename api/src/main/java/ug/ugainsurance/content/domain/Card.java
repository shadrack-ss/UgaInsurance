package ug.ugainsurance.content.domain;

import jakarta.persistence.*;
import org.hibernate.type.SqlTypes;
import org.hibernate.annotations.JdbcTypeCode;
import java.util.Map;
import java.util.List;
import java.util.ArrayList;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * One row of {@code cards}: one card — at most 60 words (NFR-U-01), naming the clauses it summarises (FR-L-06).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the content services; the table's checks and triggers (V3)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "cards")
public class Card {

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
    @Column(name = "\"position\"", nullable = false)
    private Integer position;

    @NotNull
    @Column(name = "type", nullable = false, length = Integer.MAX_VALUE)
    private String type;

    @NotNull
    @Column(name = "title", nullable = false, length = Integer.MAX_VALUE)
    private String title;

    @NotNull
    @Column(name = "body", nullable = false, length = Integer.MAX_VALUE)
    private String body;

    @Column(name = "clause_ref", length = Integer.MAX_VALUE)
    private String clauseRef;

    @NotNull
    @Column(name = "is_key_fact", nullable = false)
    private Boolean isKeyFact = true;

    @NotNull
    @Column(name = "critical", nullable = false)
    private Boolean critical = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    @Column(name = "eyebrow", length = Integer.MAX_VALUE)
    private String eyebrow;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "points")
    private List<Map<String, Object>> points = new ArrayList<>();

    @Column(name = "example", length = Integer.MAX_VALUE)
    private String example;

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

    public ContentVersion getVersion() {
        return version;
    }

    public void setVersion(ContentVersion version) {
        this.version = version;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getClauseRef() {
        return clauseRef;
    }

    public void setClauseRef(String clauseRef) {
        this.clauseRef = clauseRef;
    }

    public Boolean getIsKeyFact() {
        return isKeyFact;
    }

    public void setIsKeyFact(Boolean isKeyFact) {
        this.isKeyFact = isKeyFact;
    }

    public Boolean getCritical() {
        return critical;
    }

    public void setCritical(Boolean critical) {
        this.critical = critical;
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
    public String getEyebrow() {
        return eyebrow;
    }

    public void setEyebrow(String eyebrow) {
        this.eyebrow = eyebrow;
    }

    public List<Map<String, Object>> getPoints() {
        return points;
    }

    public void setPoints(List<Map<String, Object>> points) {
        this.points = points;
    }

    public String getExample() {
        return example;
    }

    public void setExample(String example) {
        this.example = example;
    }
}
