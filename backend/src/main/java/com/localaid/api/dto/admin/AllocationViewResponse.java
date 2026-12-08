package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.DispatchStatus;

import java.math.BigDecimal;
import java.time.Instant;

public record AllocationViewResponse(
        Long id,
        Long recommendationId,
        Long incidentId,
        String incidentTitle,
        BigDecimal incidentLatitude,
        BigDecimal incidentLongitude,
        Long resourceId,
        String resourceName,
        BigDecimal resourceLatitude,
        BigDecimal resourceLongitude,
        int allocatedLiters,
        DispatchStatus dispatchStatus,
        String approvedByName,
        Instant createdAt
) {
}
