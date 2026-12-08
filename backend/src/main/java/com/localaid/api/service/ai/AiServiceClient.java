package com.localaid.api.service.ai;

import java.util.Optional;

public interface AiServiceClient {

    Optional<AiServiceDtos.IntakeAnalyzeResultPayload> analyzeIntake(AiServiceDtos.IntakeAnalyzePayload payload);

    Optional<AiServiceDtos.CoordinationPlanResultPayload> planCoordination(AiServiceDtos.CoordinationPlanPayload payload);
}
