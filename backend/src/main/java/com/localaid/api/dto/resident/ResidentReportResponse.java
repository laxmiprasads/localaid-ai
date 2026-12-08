package com.localaid.api.dto.resident;

import com.localaid.api.domain.enums.*;

import java.math.BigDecimal;
import java.time.Instant;

public record ResidentReportResponse(
        Long id,
        Long residentId,
        String residentName,
        Long incidentId,
        String incidentTitle,
        boolean duplicate,
        BigDecimal latitude,
        BigDecimal longitude,
        String addressLabel,
        DisruptionType disruptionType,
        Severity severity,
        int affectedPeople,
        String description,
        ReportStatus status,
        IncidentStatus incidentStatus,
        VerificationStatus incidentVerificationStatus,
        boolean requiresHumanVerification,
        Instant createdAt
) {
}
