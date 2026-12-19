package ug.ugainsurance.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;

/** What a glossary term means on one product (Figma: "On your motor cover"). */
@Entity
@Table(name = "glossary_examples")
public class GlossaryExample {

    @Id
    private UUID id;

    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @Column(name = "term_id", nullable = false)
    private UUID termId;

    @Column(name = "product_id", nullable = false)
    private UUID productId;

    @Column(name = "example", nullable = false)
    private String example;

    public UUID getId() { return id; }
    public UUID getTermId() { return termId; }
    public UUID getProductId() { return productId; }
    public String getExample() { return example; }
}
