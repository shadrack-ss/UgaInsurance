package ug.ugainsurance.applications.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.UUID;

/** One move of an application between states; never changed or deleted (SDD 3.2). */
@Entity
@Table(name = "application_events")
public class ApplicationEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    private UUID id;

    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @Column(name = "application_id", nullable = false)
    private UUID applicationId;

    @Column(name = "from_status")
    private String fromStatus;

    @Column(name = "to_status", nullable = false)
    private String toStatus;

    @Column(name = "actor_type", nullable = false)
    private String actorType;

    @Column(name = "actor_client_id")
    private UUID actorClientId;

    @Column(name = "actor_staff_id")
    private UUID actorStaffId;

    @Column(name = "note")
    private String note;

    @Column(name = "at", nullable = false)
    private OffsetDateTime at = OffsetDateTime.now();

    protected ApplicationEvent() {
    }

    public ApplicationEvent(UUID insurerId, UUID applicationId, String fromStatus, String toStatus, String actorType,
                            UUID actorClientId, UUID actorStaffId, String note) {
        this.insurerId = insurerId;
        this.applicationId = applicationId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actorType = actorType;
        this.actorClientId = actorClientId;
        this.actorStaffId = actorStaffId;
        this.note = note;
    }

    public UUID getId() { return id; }
    public UUID getApplicationId() { return applicationId; }
    public String getFromStatus() { return fromStatus; }
    public String getToStatus() { return toStatus; }
    public String getActorType() { return actorType; }
    public UUID getActorClientId() { return actorClientId; }
    public UUID getActorStaffId() { return actorStaffId; }
    public String getNote() { return note; }
    public OffsetDateTime getAt() { return at; }
}
