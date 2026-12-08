package com.localaid.api.service.intake;

import com.localaid.api.service.ai.AiServiceClient;
import com.localaid.api.service.ai.AiServiceDtos;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.stream.Collectors;

@Service
@Primary
public class HybridIntakeAnalyzer implements IncidentIntakeAnalyzer {

    private final AiServiceClient aiServiceClient;
    private final DeterministicIntakeAnalyzer fallbackAnalyzer;

    public HybridIntakeAnalyzer(
            AiServiceClient aiServiceClient,
            DeterministicIntakeAnalyzer fallbackAnalyzer
    ) {
        this.aiServiceClient = aiServiceClient;
        this.fallbackAnalyzer = fallbackAnalyzer;
    }

    @Override
    public IntakeAnalysisResult analyze(IntakeAnalysisCommand command) {
        IntakeAnalysisResult deterministicResult = fallbackAnalyzer.analyze(command);

        AiServiceDtos.IntakeAnalyzePayload payload = new AiServiceDtos.IntakeAnalyzePayload(
                command.disruptionType(),
                command.severity(),
                command.affectedPeople(),
                command.latitude().doubleValue(),
                command.longitude().doubleValue(),
                command.addressLabel(),
                command.description(),
                command.nearbyOpenIncidents().stream()
                        .map(c -> new AiServiceDtos.NearbyIncidentPayload(
                                c.id(),
                                c.title(),
                                c.primaryType(),
                                c.severity(),
                                c.latitude().doubleValue(),
                                c.longitude().doubleValue(),
                                c.distanceKm()
                        ))
                        .toList()
        );

        return aiServiceClient.analyzeIntake(payload)
                .map(ai -> mergeWithGuardrails(command, deterministicResult, ai))
                .orElse(deterministicResult);
    }

    private IntakeAnalysisResult mergeWithGuardrails(
            IntakeAnalysisCommand command,
            IntakeAnalysisResult deterministic,
            AiServiceDtos.IntakeAnalyzeResultPayload ai
    ) {
        boolean contaminationSuspected = deterministic.contaminationSuspected() || ai.contaminationSuspected();

        Set<Long> validCandidateIds = command.nearbyOpenIncidents().stream()
                .filter(c -> c.distanceKm() <= DeterministicIntakeAnalyzer.DUPLICATE_RADIUS_KM)
                .map(IncidentCandidate::id)
                .collect(Collectors.toSet());

        Long matchedIncidentId = (ai.matchedIncidentId() != null && validCandidateIds.contains(ai.matchedIncidentId()))
                ? ai.matchedIncidentId()
                : null;

        int clampedDemand = Math.max(100, Math.min(500_000, ai.estimatedDemandLiters()));
        String title = (ai.normalizedTitle() != null && !ai.normalizedTitle().isBlank())
                ? (ai.normalizedTitle().length() > 200 ? ai.normalizedTitle().substring(0, 200) : ai.normalizedTitle())
                : deterministic.normalizedTitle();

        var suggestedSeverity = ai.suggestedSeverity() != null
                ? ai.suggestedSeverity()
                : deterministic.suggestedSeverity();
        if (contaminationSuspected && suggestedSeverity.ordinal() < com.localaid.api.domain.enums.Severity.HIGH.ordinal()) {
            suggestedSeverity = com.localaid.api.domain.enums.Severity.HIGH;
        }

        return new IntakeAnalysisResult(
                title,
                suggestedSeverity,
                contaminationSuspected,
                matchedIncidentId,
                clampedDemand,
                ai.analysisSummary() != null ? ai.analysisSummary() : deterministic.analysisSummary()
        );
    }
}
