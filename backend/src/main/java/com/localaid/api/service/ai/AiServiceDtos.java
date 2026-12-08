package com.localaid.api.service.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.RecommendationSourceMode;
import com.localaid.api.domain.enums.ResourceType;
import com.localaid.api.domain.enums.Severity;

import java.util.List;

public final class AiServiceDtos {

    private AiServiceDtos() {
    }

    public record NearbyIncidentPayload(
            Long id,
            String title,
            @JsonProperty("primary_type") DisruptionType primaryType,
            Severity severity,
            double latitude,
            double longitude,
            @JsonProperty("distance_km") double distanceKm
    ) {
    }

    public record IntakeAnalyzePayload(
            @JsonProperty("disruption_type") DisruptionType disruptionType,
            Severity severity,
            @JsonProperty("affected_people") int affectedPeople,
            double latitude,
            double longitude,
            @JsonProperty("address_label") String addressLabel,
            String description,
            @JsonProperty("nearby_open_incidents") List<NearbyIncidentPayload> nearbyOpenIncidents
    ) {
    }

    public record IntakeAnalyzeResultPayload(
            @JsonProperty("normalized_title") String normalizedTitle,
            @JsonProperty("suggested_severity") Severity suggestedSeverity,
            @JsonProperty("contamination_suspected") boolean contaminationSuspected,
            @JsonProperty("matched_incident_id") Long matchedIncidentId,
            @JsonProperty("duplicate_confidence") double duplicateConfidence,
            @JsonProperty("estimated_demand_liters") int estimatedDemandLiters,
            @JsonProperty("analysis_summary") String analysisSummary,
            @JsonProperty("agent_trace") List<String> agentTrace,
            @JsonProperty("source_mode") RecommendationSourceMode sourceMode
    ) {
    }

    public record IncidentPayload(
            Long id,
            String title,
            double latitude,
            double longitude,
            @JsonProperty("primary_type") DisruptionType primaryType,
            Severity severity,
            @JsonProperty("estimated_affected_people") int estimatedAffectedPeople,
            @JsonProperty("remaining_demand_liters") int remainingDemandLiters,
            @JsonProperty("requires_human_verification") boolean requiresHumanVerification,
            @JsonProperty("verification_status") String verificationStatus,
            @JsonProperty("report_count") long reportCount
    ) {
    }

    public record ResourcePayload(
            Long id,
            String name,
            @JsonProperty("resource_type") ResourceType resourceType,
            double latitude,
            double longitude,
            @JsonProperty("available_liters") int availableLiters,
            @JsonProperty("safety_verified") boolean safetyVerified,
            String status
    ) {
    }

    public record CoordinationPlanPayload(
            List<IncidentPayload> incidents,
            List<ResourcePayload> resources,
            @JsonProperty("max_radius_km") double maxRadiusKm
    ) {
    }

    public record RecommendationProposalPayload(
            @JsonProperty("incident_id") Long incidentId,
            @JsonProperty("resource_id") Long resourceId,
            @JsonProperty("recommended_liters") int recommendedLiters,
            @JsonProperty("distance_km") double distanceKm,
            @JsonProperty("priority_score") double priorityScore,
            @JsonProperty("ai_reasoning") String aiReasoning,
            @JsonProperty("safety_flags") String safetyFlags
    ) {
    }

    public record CoordinationPlanResultPayload(
            List<RecommendationProposalPayload> recommendations,
            @JsonProperty("executive_summary") String executiveSummary,
            @JsonProperty("dispatch_sequence_notes") List<String> dispatchSequenceNotes,
            @JsonProperty("shortfall_alerts") List<String> shortfallAlerts,
            @JsonProperty("safety_notices") List<String> safetyNotices,
            @JsonProperty("agent_trace") List<String> agentTrace,
            @JsonProperty("source_mode") RecommendationSourceMode sourceMode
    ) {
    }
}
