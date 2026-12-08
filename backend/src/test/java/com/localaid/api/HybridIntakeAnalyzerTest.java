package com.localaid.api;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.RecommendationSourceMode;
import com.localaid.api.domain.enums.Severity;
import com.localaid.api.service.ai.AiServiceClient;
import com.localaid.api.service.ai.AiServiceDtos;
import com.localaid.api.service.intake.DeterministicIntakeAnalyzer;
import com.localaid.api.service.intake.HybridIntakeAnalyzer;
import com.localaid.api.service.intake.IncidentIntakeAnalyzer;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class HybridIntakeAnalyzerTest {

    @Test
    void delegatesToAiClientAndEnforcesContaminationAndCandidateIdGuardrails() {
        AiServiceClient aiClient = Mockito.mock(AiServiceClient.class);
        HybridIntakeAnalyzer analyzer = new HybridIntakeAnalyzer(aiClient, new DeterministicIntakeAnalyzer());

        // Mock AI returning a hallucinated incident ID (999) and contamination_suspected=false
        when(aiClient.analyzeIntake(any())).thenReturn(Optional.of(
                new AiServiceDtos.IntakeAnalyzeResultPayload(
                        "AI Normalized Title",
                        Severity.LOW,
                        false,
                        999L,
                        0.9,
                        850,
                        "AI summary",
                        List.of("Incident Reporting Agent", "Duplicate Detection Agent", "Demand Prediction Agent"),
                        RecommendationSourceMode.GEMINI_LANGGRAPH
                )
        ));

        IncidentIntakeAnalyzer.IntakeAnalysisCommand command = new IncidentIntakeAnalyzer.IntakeAnalysisCommand(
                DisruptionType.NO_WATER,
                Severity.LOW,
                15,
                new BigDecimal("12.971600"),
                new BigDecimal("77.594600"),
                "Oak St",
                "Tap water has sewage smell and looks brown",
                List.of(new IncidentIntakeAnalyzer.IncidentCandidate(
                        10L, "Existing Outage", DisruptionType.NO_WATER, Severity.MEDIUM,
                        new BigDecimal("12.971800"), new BigDecimal("77.594700"), 0.12
                ))
        );

        IncidentIntakeAnalyzer.IntakeAnalysisResult result = analyzer.analyze(command);

        assertThat(result.normalizedTitle()).isEqualTo("AI Normalized Title");
        // Keyword contamination guardrail overrides AI false -> true & bumps severity >= HIGH
        assertThat(result.contaminationSuspected()).isTrue();
        assertThat(result.suggestedSeverity().ordinal()).isGreaterThanOrEqualTo(Severity.HIGH.ordinal());
        // Hallucinated incident ID 999 is rejected
        assertThat(result.matchedIncidentId()).isNull();
        assertThat(result.estimatedDemandLiters()).isEqualTo(850);
    }

    @Test
    void fallsBackToDeterministicAnalyzerWhenAiClientIsUnavailable() {
        AiServiceClient aiClient = Mockito.mock(AiServiceClient.class);
        when(aiClient.analyzeIntake(any())).thenReturn(Optional.empty());

        HybridIntakeAnalyzer analyzer = new HybridIntakeAnalyzer(aiClient, new DeterministicIntakeAnalyzer());
        IncidentIntakeAnalyzer.IntakeAnalysisCommand command = new IncidentIntakeAnalyzer.IntakeAnalysisCommand(
                DisruptionType.NO_WATER,
                Severity.MEDIUM,
                10,
                new BigDecimal("12.971600"),
                new BigDecimal("77.594600"),
                "Maple Ave",
                "Dry taps",
                List.of(new IncidentIntakeAnalyzer.IncidentCandidate(
                        5L, "Water Supply Outage - Maple Ave", DisruptionType.NO_WATER, Severity.MEDIUM,
                        new BigDecimal("12.972000"), new BigDecimal("77.594900"), 0.15
                ))
        );

        IncidentIntakeAnalyzer.IntakeAnalysisResult result = analyzer.analyze(command);
        assertThat(result.matchedIncidentId()).isEqualTo(5L);
        assertThat(result.estimatedDemandLiters()).isEqualTo(250);
    }
}
