package com.localaid.api.dto.resident;

import com.localaid.api.domain.enums.ResourceStatus;
import com.localaid.api.domain.enums.ResourceType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record NearbyResourceResponse(
        Long id,
        String name,
        ResourceType resourceType,
        BigDecimal latitude,
        BigDecimal longitude,
        int availableLiters,
        ResourceStatus status,
        LocalDateTime availableUntil,
        Double distanceKm
) {
}
