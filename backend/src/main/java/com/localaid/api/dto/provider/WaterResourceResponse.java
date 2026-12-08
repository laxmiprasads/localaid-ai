package com.localaid.api.dto.provider;

import com.localaid.api.domain.enums.ResourceStatus;
import com.localaid.api.domain.enums.ResourceType;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;

public record WaterResourceResponse(
        Long id,
        Long providerId,
        String providerName,
        String name,
        ResourceType resourceType,
        BigDecimal latitude,
        BigDecimal longitude,
        int totalCapacityLiters,
        int availableLiters,
        boolean safetyVerified,
        ResourceStatus status,
        LocalDateTime availableUntil,
        Instant updatedAt
) {
}
