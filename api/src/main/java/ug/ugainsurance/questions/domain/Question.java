package ug.ugainsurance.questions.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One row of {@code question}: A client's question about a product or card, and the staff answer (FR-L-14,
 * FR-S-09).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the questions services; the table's checks and triggers (see the
 * migrations) hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "question")
public class Question {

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

    @Column(name = "card_id")
    private UUID cardId;

    @NotNull
    @Column(name = "body", nullable = false, length = Integer.MAX_VALUE)
    private String body;

    @Column(name = "answer", length = Integer.MAX_VALUE)
    private String answer;

    @Column(name = "answered_by")
    private UUID answeredById;

    @Column(name = "clause_ref", length = Integer.MAX_VALUE)
    private String clauseRef;

    @NotNull
    @Column(name = "asked_at", nullable = false)
    private OffsetDateTime askedAt = OffsetDateTime.now();

    @Column(name = "answered_at")
    private OffsetDateTime answeredAt;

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

    public UUID getCardId() {
        return cardId;
    }

    public void setCardId(UUID cardId) {
        this.cardId = cardId;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public UUID getAnsweredById() {
        return answeredById;
    }

    public void setAnsweredById(UUID answeredById) {
        this.answeredById = answeredById;
    }

    public String getClauseRef() {
        return clauseRef;
    }

    public void setClauseRef(String clauseRef) {
        this.clauseRef = clauseRef;
    }

    public OffsetDateTime getAskedAt() {
        return askedAt;
    }

    public void setAskedAt(OffsetDateTime askedAt) {
        this.askedAt = askedAt;
    }

    public OffsetDateTime getAnsweredAt() {
        return answeredAt;
    }

    public void setAnsweredAt(OffsetDateTime answeredAt) {
        this.answeredAt = answeredAt;
    }
}
