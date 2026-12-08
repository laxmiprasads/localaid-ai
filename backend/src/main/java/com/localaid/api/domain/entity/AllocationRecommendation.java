package com.localaid.api.domain.entity;

import com.localaid.api.domain.enums.RecommendationSourceMode;
import com.localaid.api.domain.enums.RecommendationStatus;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "allocation_recommendations")
public class AllocationRecommendation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "batch_id", nullable = false, length = 36)
    private String batchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "incident_id", nullable = false)
    private Incident incident;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "resource_id", nullable = false)
    private WaterResource resource;

    @Column(name = "recommended_liters", nullable = false)
    private int recommendedLiters;

    @Column(name = "distance_km", nullable = false, precision = 8, scale = 3)
    private BigDecimal distanceKm;

    @Column(name = "priority_score", nullable = false, precision = 5, scale = 2)
    private BigDecimal priorityScore;

    @Column(name = "ai_reasoning", nullable = false, columnDefinition = "TEXT")
    private String aiReasoning;

    @Column(name = "safety_flags", length = 500)
    private String safetyFlags;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_mode", nullable = false, length = 30)
    private RecommendationSourceMode sourceMode = RecommendationSourceMode.GEMINI_LANGGRAPH;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RecommendationStatus status = RecommendationStatus.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private User reviewedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }

    public Incident getIncident() { return incident; }
    public void setIncident(Incident incident) { this.incident = incident; }

    public WaterResource getResource() { return resource; }
    public void setResource(WaterResource resource) { this.resource = resource; }

    public int getRecommendedLiters() { return recommendedLiters; }
    public void setRecommendedLiters(int recommendedLiters) { this.recommendedLiters = recommendedLiters; }

    public BigDecimal getDistanceKm() { return distanceKm; }
    public void setDistanceKm(BigDecimal distanceKm) { this.distanceKm = distanceKm; }

    public BigDecimal getPriorityScore() { return priorityScore; }
    public void setPriorityScore(BigDecimal priorityScore) { this.priorityScore = priorityScore; }

    public String getAiReasoning() { return aiReasoning; }
    public void setAiReasoning(String aiReasoning) { this.aiReasoning = aiReasoning; }

    public String getSafetyFlags() { return safetyFlags; }
    public void setSafetyFlags(String safetyFlags) { this.safetyFlags = safetyFlags; }

    public RecommendationSourceMode getSourceMode() { return sourceMode; }
    public void setSourceMode(RecommendationSourceMode sourceMode) { this.sourceMode = sourceMode; }

    public RecommendationStatus getStatus() { return status; }
    public void setStatus(RecommendationStatus status) { this.status = status; }

    public User getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(User reviewedBy) { this.reviewedBy = reviewedBy; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
}
