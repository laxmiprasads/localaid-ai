package com.localaid.api.dto.admin;

import jakarta.validation.constraints.Min;

public record ApproveRecommendationRequest(
        @Min(value = 1, message = "Allocated liters must be at least 1")
        Integer allocatedLiters
) {
}
