package com.localaid.api.dto.provider;

import com.localaid.api.domain.enums.ResourceType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CreateWaterResourceRequest(
        @NotBlank(message = "Resource name is required")
        @Size(max = 160, message = "Name must be at most 160 characters")
        String name,

        @NotNull(message = "Resource type is required")
        ResourceType resourceType,

        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
        BigDecimal latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
        BigDecimal longitude,

        @Min(value = 1, message = "Total capacity must be at least 1 liter")
        int totalCapacityLiters,

        @Min(value = 0, message = "Available liters cannot be negative")
        Integer availableLiters,

        Boolean safetyVerified,

        LocalDateTime availableUntil
) {
}
