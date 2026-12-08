package com.localaid.api.service.intake;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.Severity;

import java.math.BigDecimal;
import java.util.List;

public interface IncidentIntakeAnalyzer {

    IntakeAnalysisResult analyze(IntakeAnalysisCommand command);

    record IncidentCandidate(
            Long id,
            String title,
            DisruptionType primaryType,
            Severity severity,
            BigDecimal latitude,
            BigDecimal longitude,
            double distanceKm
    ) {
    }

    record IntakeAnalysisCommand(
            DisruptionType disruptionType,
            Severity severity,
            int affectedPeople,
            BigDecimal latitude,
            BigDecimal longitude,
            String addressLabel,
            String description,
            List<IncidentCandidate> nearbyOpenIncidents
    ) {
    }

    record IntakeAnalysisResult(
            String normalizedTitle,
            Severity suggestedSeverity,
            boolean contaminationSuspected,
            Long matchedIncidentId,
            int estimatedDemandLiters,
            String analysisSummary
    ) {
    }
}
