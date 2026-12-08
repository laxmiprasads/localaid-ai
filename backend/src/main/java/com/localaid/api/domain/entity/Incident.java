package com.localaid.api.domain.entity;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.IncidentStatus;
import com.localaid.api.domain.enums.Severity;
import com.localaid.api.domain.enums.VerificationStatus;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "incidents")
public class Incident {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal latitude;

    @Column(nullable = false, precision = 9, scale = 6)
    private BigDecimal longitude;

    @Enumerated(EnumType.STRING)
    @Column(name = "primary_type", nullable = false, length = 30)
    private DisruptionType primaryType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Severity severity = Severity.MEDIUM;

    @Column(name = "estimated_affected_people", nullable = false)
    private int estimatedAffectedPeople = 1;

    @Column(name = "estimated_demand_liters", nullable = false)
    private int estimatedDemandLiters = 500;

    @Column(name = "allocated_liters", nullable = false)
    private int allocatedLiters = 0;

    @Column(name = "requires_human_verification", nullable = false)
    private boolean requiresHumanVerification = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", nullable = false, length = 30)
    private VerificationStatus verificationStatus = VerificationStatus.UNVERIFIED;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private IncidentStatus status = IncidentStatus.OPEN;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) createdAt = now;
        if (updatedAt == null) updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public BigDecimal getLatitude() { return latitude; }
    public void setLatitude(BigDecimal latitude) { this.latitude = latitude; }

    public BigDecimal getLongitude() { return longitude; }
    public void setLongitude(BigDecimal longitude) { this.longitude = longitude; }

    public DisruptionType getPrimaryType() { return primaryType; }
    public void setPrimaryType(DisruptionType primaryType) { this.primaryType = primaryType; }

    public Severity getSeverity() { return severity; }
    public void setSeverity(Severity severity) { this.severity = severity; }

    public int getEstimatedAffectedPeople() { return estimatedAffectedPeople; }
    public void setEstimatedAffectedPeople(int estimatedAffectedPeople) { this.estimatedAffectedPeople = estimatedAffectedPeople; }

    public int getEstimatedDemandLiters() { return estimatedDemandLiters; }
    public void setEstimatedDemandLiters(int estimatedDemandLiters) { this.estimatedDemandLiters = estimatedDemandLiters; }

    public int getAllocatedLiters() { return allocatedLiters; }
    public void setAllocatedLiters(int allocatedLiters) { this.allocatedLiters = allocatedLiters; }

    public boolean isRequiresHumanVerification() { return requiresHumanVerification; }
    public void setRequiresHumanVerification(boolean requiresHumanVerification) { this.requiresHumanVerification = requiresHumanVerification; }

    public VerificationStatus getVerificationStatus() { return verificationStatus; }
    public void setVerificationStatus(VerificationStatus verificationStatus) { this.verificationStatus = verificationStatus; }

    public IncidentStatus getStatus() { return status; }
    public void setStatus(IncidentStatus status) { this.status = status; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
