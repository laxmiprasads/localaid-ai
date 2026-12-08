package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.IncidentStatus;
import com.localaid.api.domain.enums.Severity;
import com.localaid.api.domain.enums.VerificationStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record IncidentSummaryResponse(
        Long id,
        String title,
        BigDecimal latitude,
        BigDecimal longitude,
        DisruptionType primaryType,
        Severity severity,
        int estimatedAffectedPeople,
        int estimatedDemandLiters,
        int allocatedLiters,
        int remainingDemandLiters,
        boolean requiresHumanVerification,
        VerificationStatus verificationStatus,
        IncidentStatus status,
        long reportCount,
        Instant createdAt,
        Instant updatedAt
) {
}
