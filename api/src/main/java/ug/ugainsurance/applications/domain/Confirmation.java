package ug.ugainsurance.applications.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One row of {@code confirmations}: proof a client saw and accepted a quote — the exact content version shown
 * (settles disputes, NFR-C-01).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the applications services; the table's checks and triggers (see the
 * migrations) hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "confirmations")
public class Confirmation {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "quote_id", nullable = false)
    private Quote quote;

    @NotNull
    @Column(name = "version_id", nullable = false)
    private UUID versionId;

    @NotNull
    @Column(name = "confirmed_by", nullable = false)
    private UUID confirmedById;

    @NotNull
    @Column(name = "frequency", nullable = false, length = Integer.MAX_VALUE)
    private String frequency;

    @NotNull
    @Column(name = "confirmed_at", nullable = false)
    private OffsetDateTime confirmedAt = OffsetDateTime.now();

    @Column(name = "signed_at")
    private OffsetDateTime signedAt;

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

    public Quote getQuote() {
        return quote;
    }

    public void setQuote(Quote quote) {
        this.quote = quote;
    }

    public UUID getVersionId() {
        return versionId;
    }

    public void setVersionId(UUID versionId) {
        this.versionId = versionId;
    }

    public UUID getConfirmedById() {
        return confirmedById;
    }

    public void setConfirmedById(UUID confirmedById) {
        this.confirmedById = confirmedById;
    }

    public String getFrequency() {
        return frequency;
    }

    public void setFrequency(String frequency) {
        this.frequency = frequency;
    }

    public OffsetDateTime getConfirmedAt() {
        return confirmedAt;
    }

    public void setConfirmedAt(OffsetDateTime confirmedAt) {
        this.confirmedAt = confirmedAt;
    }

    public OffsetDateTime getSignedAt() {
        return signedAt;
    }

    public void setSignedAt(OffsetDateTime signedAt) {
        this.signedAt = signedAt;
    }
}
