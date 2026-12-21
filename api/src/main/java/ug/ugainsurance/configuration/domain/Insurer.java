package ug.ugainsurance.configuration.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * One row of {@code insurers}: one licensed insurer using the platform. Every other table carries insurer_id.
 *
 * <p>Mapping only. The rules for this record live in the configuration services; the table's checks and
 * triggers (V1) hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "insurers")
public class Insurer {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "code", nullable = false, length = Integer.MAX_VALUE)
    private String code;

    @NotNull
    @Column(name = "name", nullable = false, length = Integer.MAX_VALUE)
    private String name;

    @Column(name = "logo_url", length = Integer.MAX_VALUE)
    private String logoUrl;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "colours", nullable = false)
    private Map<String, Object> colours = new HashMap<>();

    @Column(name = "sms_sender_name", length = Integer.MAX_VALUE)
    private String smsSenderName;

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "enabled_modules", nullable = false)
    private Map<String, Object> enabledModules = new HashMap<>(Map.of("learn", true, "apply", true, "claim", true));

    @NotNull
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "settings", nullable = false)
    private Map<String, Object> settings = new HashMap<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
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

    public String getLogoUrl() {
        return logoUrl;
    }

    public void setLogoUrl(String logoUrl) {
        this.logoUrl = logoUrl;
    }

    public Map<String, Object> getColours() {
        return colours;
    }

    public void setColours(Map<String, Object> colours) {
        this.colours = colours;
    }

    public String getSmsSenderName() {
        return smsSenderName;
    }

    public void setSmsSenderName(String smsSenderName) {
        this.smsSenderName = smsSenderName;
    }

    public Map<String, Object> getEnabledModules() {
        return enabledModules;
    }

    public void setEnabledModules(Map<String, Object> enabledModules) {
        this.enabledModules = enabledModules;
    }

    public Map<String, Object> getSettings() {
        return settings;
    }

    public void setSettings(Map<String, Object> settings) {
        this.settings = settings;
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
}
