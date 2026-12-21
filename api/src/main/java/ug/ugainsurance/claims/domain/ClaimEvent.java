package ug.ugainsurance.claims.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.hibernate.annotations.Immutable;

/**
 * One row of {@code claim_events}: append-only history — every status change writes one row (NFR-R-05).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * Rows are never changed once written: the database refuses an update or delete. The rules for this record
 * live in the claims services; the table's checks and triggers (V6) hold the line if a service
 * ever gets one wrong.
 */
@Entity
@Immutable
@Table(name = "claim_events")
public class ClaimEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false)
    private Claim claim;

    @Column(name = "from_status", length = Integer.MAX_VALUE)
    private String fromStatus;

    @NotNull
    @Column(name = "to_status", nullable = false, length = Integer.MAX_VALUE)
    private String toStatus;

    @NotNull
    @Column(name = "actor_type", nullable = false, length = Integer.MAX_VALUE)
    private String actorType;

    @Column(name = "actor_client_id")
    private UUID actorClientId;

    @Column(name = "actor_staff_id")
    private UUID actorStaffId;

    @Column(name = "reason", length = Integer.MAX_VALUE)
    private String reason;

    @NotNull
    @Column(name = "at", nullable = false)
    private OffsetDateTime at = OffsetDateTime.now();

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

    public Claim getClaim() {
        return claim;
    }

    public void setClaim(Claim claim) {
        this.claim = claim;
    }

    public String getFromStatus() {
        return fromStatus;
    }

    public void setFromStatus(String fromStatus) {
        this.fromStatus = fromStatus;
    }

    public String getToStatus() {
        return toStatus;
    }

    public void setToStatus(String toStatus) {
        this.toStatus = toStatus;
    }

    public String getActorType() {
        return actorType;
    }

    public void setActorType(String actorType) {
        this.actorType = actorType;
    }

    public UUID getActorClientId() {
        return actorClientId;
    }

    public void setActorClientId(UUID actorClientId) {
        this.actorClientId = actorClientId;
    }

    public UUID getActorStaffId() {
        return actorStaffId;
    }

    public void setActorStaffId(UUID actorStaffId) {
        this.actorStaffId = actorStaffId;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public OffsetDateTime getAt() {
        return at;
    }

    public void setAt(OffsetDateTime at) {
        this.at = at;
    }
}
