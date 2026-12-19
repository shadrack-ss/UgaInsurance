package ug.ugainsurance.content.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One insurance term and its plain definition, in one language (FR-L-08). */
@Entity
@Table(name = "glossary_terms")
public class GlossaryTerm {

    @Id
    private UUID id;

    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @Column(name = "language", nullable = false)
    private String language;

    @Column(name = "term", nullable = false)
    private String term;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "aliases", nullable = false)
    private List<String> aliases = new ArrayList<>();

    @Column(name = "definition", nullable = false)
    private String definition;

    @Column(name = "also_called")
    private String alsoCalled;

    @Column(name = "card_type")
    private String cardType;

    @Column(name = "active", nullable = false)
    private Boolean active = true;

    public UUID getId() { return id; }
    public UUID getInsurerId() { return insurerId; }
    public String getLanguage() { return language; }
    public String getTerm() { return term; }
    public List<String> getAliases() { return aliases; }
    public String getDefinition() { return definition; }
    public String getAlsoCalled() { return alsoCalled; }
    public String getCardType() { return cardType; }
    public Boolean getActive() { return active; }
}
