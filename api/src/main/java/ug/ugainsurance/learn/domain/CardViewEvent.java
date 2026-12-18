package ug.ugainsurance.learn.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

@Entity
@Table(name = "card_view_events")
public class CardViewEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @Column(name = "device_random_id", nullable = false, length = Integer.MAX_VALUE)
    private String deviceRandomId;

    @NotNull
    @Column(name = "card_id", nullable = false)
    private UUID cardId;

    @NotNull
    @Column(name = "seconds", nullable = false)
    private Integer seconds;

    @Column(name = "check_correct")
    private Boolean checkCorrect;

    @NotNull
    @Column(name = "viewed_at", nullable = false)
    private OffsetDateTime viewedAt = OffsetDateTime.now();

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

    public String getDeviceRandomId() {
        return deviceRandomId;
    }

    public void setDeviceRandomId(String deviceRandomId) {
        this.deviceRandomId = deviceRandomId;
    }

    public UUID getCardId() {
        return cardId;
    }

    public void setCardId(UUID cardId) {
        this.cardId = cardId;
    }

    public Integer getSeconds() {
        return seconds;
    }

    public void setSeconds(Integer seconds) {
        this.seconds = seconds;
    }

    public Boolean getCheckCorrect() {
        return checkCorrect;
    }

    public void setCheckCorrect(Boolean checkCorrect) {
        this.checkCorrect = checkCorrect;
    }

    public OffsetDateTime getViewedAt() {
        return viewedAt;
    }

    public void setViewedAt(OffsetDateTime viewedAt) {
        this.viewedAt = viewedAt;
    }
}
