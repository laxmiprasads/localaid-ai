package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.RecommendationSourceMode;

import java.time.Instant;
import java.util.List;

public record CoordinationPlanResponse(
        String batchId,
        String executiveSummary,
        List<String> dispatchSequenceNotes,
        List<String> shortfallAlerts,
        List<String> safetyNotices,
        List<String> agentTrace,
        RecommendationSourceMode sourceMode,
        Instant createdAt,
        List<RecommendationViewResponse> recommendations
) {
}
