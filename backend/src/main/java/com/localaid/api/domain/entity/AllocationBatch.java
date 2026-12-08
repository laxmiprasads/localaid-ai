package com.localaid.api.domain.entity;

import com.localaid.api.domain.enums.RecommendationSourceMode;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "allocation_batches")
public class AllocationBatch {

    @Id
    @Column(name = "batch_id", nullable = false, length = 36)
    private String batchId;

    @Column(name = "executive_summary", nullable = false, columnDefinition = "TEXT")
    private String executiveSummary;

    @Column(name = "dispatch_sequence_notes", columnDefinition = "TEXT")
    private String dispatchSequenceNotes;

    @Column(name = "shortfall_alerts", columnDefinition = "TEXT")
    private String shortfallAlerts;

    @Column(name = "safety_notices", columnDefinition = "TEXT")
    private String safetyNotices;

    @Column(name = "agent_trace", length = 500)
    private String agentTrace;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_mode", nullable = false, length = 30)
    private RecommendationSourceMode sourceMode = RecommendationSourceMode.GEMINI_LANGGRAPH;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    public String getBatchId() { return batchId; }
    public void setBatchId(String batchId) { this.batchId = batchId; }

    public String getExecutiveSummary() { return executiveSummary; }
    public void setExecutiveSummary(String executiveSummary) { this.executiveSummary = executiveSummary; }

    public String getDispatchSequenceNotes() { return dispatchSequenceNotes; }
    public void setDispatchSequenceNotes(String dispatchSequenceNotes) { this.dispatchSequenceNotes = dispatchSequenceNotes; }

    public String getShortfallAlerts() { return shortfallAlerts; }
    public void setShortfallAlerts(String shortfallAlerts) { this.shortfallAlerts = shortfallAlerts; }

    public String getSafetyNotices() { return safetyNotices; }
    public void setSafetyNotices(String safetyNotices) { this.safetyNotices = safetyNotices; }

    public String getAgentTrace() { return agentTrace; }
    public void setAgentTrace(String agentTrace) { this.agentTrace = agentTrace; }

    public RecommendationSourceMode getSourceMode() { return sourceMode; }
    public void setSourceMode(RecommendationSourceMode sourceMode) { this.sourceMode = sourceMode; }

    public User getCreatedBy() { return createdBy; }
    public void setCreatedBy(User createdBy) { this.createdBy = createdBy; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
