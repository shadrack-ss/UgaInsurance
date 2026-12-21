package ug.ugainsurance.staff.domain;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One row of {@code staff_permission}: A permission given to one person, such as seeing health answers (SDD
 * 5.2.2). Granting or withdrawing goes through approval (FK added in V7).
 *
 * <p>Mapping only. Every row carries {@code insurer_id}, so a query always names the insurer (SDD 1.4, 5.2.5).
 * The rules for this record live in the staff services; the table's checks and triggers (V2)
 * hold the line if a service ever gets one wrong.
 */
@Entity
@Table(name = "staff_permission")
public class StaffPermission {

    @Id
    @GeneratedValue(strategy = GenerationType.AUTO)
    @Column(name = "id", nullable = false)
    private UUID id;

    @NotNull
    @Column(name = "insurer_id", nullable = false)
    private UUID insurerId;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "staff_id", nullable = false)
    private StaffUser staff;

    @NotNull
    @Column(name = "permission", nullable = false, length = Integer.MAX_VALUE)
    private String permission;

    @NotNull
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "granted_by", nullable = false)
    private StaffUser grantedBy;

    @NotNull
    @Column(name = "granted_at", nullable = false)
    private OffsetDateTime grantedAt = OffsetDateTime.now();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "withdrawn_by")
    private StaffUser withdrawnBy;

    @Column(name = "withdrawn_at")
    private OffsetDateTime withdrawnAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approval_id")
    private Approval approval;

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

    public StaffUser getStaff() {
        return staff;
    }

    public void setStaff(StaffUser staff) {
        this.staff = staff;
    }

    public String getPermission() {
        return permission;
    }

    public void setPermission(String permission) {
        this.permission = permission;
    }

    public StaffUser getGrantedBy() {
        return grantedBy;
    }

    public void setGrantedBy(StaffUser grantedBy) {
        this.grantedBy = grantedBy;
    }

    public OffsetDateTime getGrantedAt() {
        return grantedAt;
    }

    public void setGrantedAt(OffsetDateTime grantedAt) {
        this.grantedAt = grantedAt;
    }

    public StaffUser getWithdrawnBy() {
        return withdrawnBy;
    }

    public void setWithdrawnBy(StaffUser withdrawnBy) {
        this.withdrawnBy = withdrawnBy;
    }

    public OffsetDateTime getWithdrawnAt() {
        return withdrawnAt;
    }

    public void setWithdrawnAt(OffsetDateTime withdrawnAt) {
        this.withdrawnAt = withdrawnAt;
    }

    public Approval getApproval() {
        return approval;
    }

    public void setApproval(Approval approval) {
        this.approval = approval;
    }
}
