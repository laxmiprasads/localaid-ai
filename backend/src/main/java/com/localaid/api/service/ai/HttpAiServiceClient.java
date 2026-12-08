package com.localaid.api.service.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Optional;

@Service
public class HttpAiServiceClient implements AiServiceClient {

    private static final Logger log = LoggerFactory.getLogger(HttpAiServiceClient.class);

    private final AiServiceProperties properties;
    private final RestClient restClient;

    public HttpAiServiceClient(AiServiceProperties properties) {
        this.properties = properties;
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(3));
        factory.setReadTimeout(Duration.ofMillis(Math.max(1000, properties.timeoutMs())));
        this.restClient = RestClient.builder()
                .baseUrl(properties.serviceUrl())
                .requestFactory(factory)
                .build();
    }

    @Override
    public Optional<AiServiceDtos.IntakeAnalyzeResultPayload> analyzeIntake(
            AiServiceDtos.IntakeAnalyzePayload payload
    ) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        try {
            AiServiceDtos.IntakeAnalyzeResultPayload response = restClient.post()
                    .uri("/api/v1/intake/analyze")
                    .header("X-Internal-Key", properties.internalKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(AiServiceDtos.IntakeAnalyzeResultPayload.class);
            return Optional.ofNullable(response);
        } catch (Exception ex) {
            log.warn("FastAPI intake analysis unavailable, falling back to deterministic rules: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public Optional<AiServiceDtos.CoordinationPlanResultPayload> planCoordination(
            AiServiceDtos.CoordinationPlanPayload payload
    ) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        try {
            AiServiceDtos.CoordinationPlanResultPayload response = restClient.post()
                    .uri("/api/v1/coordination/plan")
                    .header("X-Internal-Key", properties.internalKey())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(AiServiceDtos.CoordinationPlanResultPayload.class);
            return Optional.ofNullable(response);
        } catch (Exception ex) {
            log.warn("FastAPI coordination planning unavailable, falling back to local heuristic: {}", ex.getMessage());
            return Optional.empty();
        }
    }
}
