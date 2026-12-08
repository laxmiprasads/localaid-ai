package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.RecommendationSourceMode;
import com.localaid.api.domain.enums.RecommendationStatus;
import com.localaid.api.domain.enums.Severity;

import java.math.BigDecimal;
import java.time.Instant;

public record RecommendationViewResponse(
        Long id,
        String batchId,
        Long incidentId,
        String incidentTitle,
        Severity incidentSeverity,
        BigDecimal incidentLatitude,
        BigDecimal incidentLongitude,
        boolean incidentRequiresHumanVerification,
        Long resourceId,
        String resourceName,
        BigDecimal resourceLatitude,
        BigDecimal resourceLongitude,
        int resourceAvailableLiters,
        int recommendedLiters,
        BigDecimal distanceKm,
        BigDecimal priorityScore,
        String aiReasoning,
        String safetyFlags,
        RecommendationSourceMode sourceMode,
        RecommendationStatus status,
        Instant createdAt,
        Instant reviewedAt
) {
}
