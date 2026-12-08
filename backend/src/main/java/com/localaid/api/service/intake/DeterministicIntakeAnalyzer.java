package com.localaid.api.service.intake;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.Severity;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;

@Service
public class DeterministicIntakeAnalyzer implements IncidentIntakeAnalyzer {

    public static final double DUPLICATE_RADIUS_KM = 0.5;
    private static final int BASE_LITERS_PER_PERSON = 20;
    private static final int MIN_DEMAND_LITERS = 100;
    private static final int MAX_DEMAND_LITERS = 500_000;

    private static final List<String> CONTAMINATION_KEYWORDS = List.of(
            "contaminat", "dirty", "brown", "muddy", "sewage", "odor",
            "smell", "chemical", "unsafe", "sick", "illness", "pollut", "murky"
    );

    @Override
    public IntakeAnalysisResult analyze(IntakeAnalysisCommand command) {
        String descriptionLower = command.description() == null
                ? ""
                : command.description().toLowerCase(Locale.ROOT);

        boolean keywordContamination = CONTAMINATION_KEYWORDS.stream()
                .anyMatch(descriptionLower::contains);
        boolean contaminationSuspected = command.disruptionType() == DisruptionType.CONTAMINATION
                || keywordContamination;

        Severity suggestedSeverity = command.severity();
        if (contaminationSuspected && (suggestedSeverity == Severity.LOW || suggestedSeverity == Severity.MEDIUM)) {
            suggestedSeverity = Severity.HIGH;
        }

        DisruptionType effectiveType = contaminationSuspected
                ? DisruptionType.CONTAMINATION
                : command.disruptionType();

        Long matchedIncidentId = command.nearbyOpenIncidents().stream()
                .filter(c -> c.distanceKm() <= DUPLICATE_RADIUS_KM)
                .filter(c -> c.primaryType() == effectiveType || c.primaryType() == command.disruptionType())
                .min(Comparator.comparingDouble(IncidentCandidate::distanceKm))
                .map(IncidentCandidate::id)
                .orElse(null);

        int estimatedDemand = computeDemandLiters(command.affectedPeople(), suggestedSeverity);
        String title = buildTitle(effectiveType, command.addressLabel());
        String summary = matchedIncidentId != null
                ? "Deterministic match to open incident #" + matchedIncidentId + " within " + DUPLICATE_RADIUS_KM + " km"
                : "New incident initialized via deterministic intake rules";

        return new IntakeAnalysisResult(
                title,
                suggestedSeverity,
                contaminationSuspected,
                matchedIncidentId,
                estimatedDemand,
                summary
        );
    }

    public static int computeDemandLiters(int affectedPeople, Severity severity) {
        double multiplier = switch (severity) {
            case LOW -> 1.0;
            case MEDIUM -> 1.25;
            case HIGH -> 1.5;
            case CRITICAL -> 2.0;
        };
        long raw = Math.round(affectedPeople * BASE_LITERS_PER_PERSON * multiplier);
        return (int) Math.max(MIN_DEMAND_LITERS, Math.min(MAX_DEMAND_LITERS, raw));
    }

    private String buildTitle(DisruptionType type, String addressLabel) {
        String label = switch (type) {
            case NO_WATER -> "Water Supply Outage";
            case LOW_PRESSURE -> "Low Water Pressure";
            case CONTAMINATION -> "Suspected Water Contamination";
            case PIPE_BURST -> "Water Main / Pipe Burst";
        };
        if (addressLabel != null && !addressLabel.isBlank()) {
            String trimmed = addressLabel.trim();
            String combined = label + " - " + trimmed;
            return combined.length() > 200 ? combined.substring(0, 200) : combined;
        }
        return label;
    }
}
