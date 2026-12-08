package com.localaid.api.dto.provider;

import com.localaid.api.domain.enums.ResourceStatus;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record UpdateWaterResourceRequest(
        @Min(value = 0, message = "Available liters cannot be negative")
        Integer availableLiters,

        ResourceStatus status,

        Boolean safetyVerified,

        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
        BigDecimal latitude,

        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
        BigDecimal longitude,

        LocalDateTime availableUntil
) {
}
