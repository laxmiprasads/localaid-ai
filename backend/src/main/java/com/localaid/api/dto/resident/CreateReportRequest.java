package com.localaid.api.dto.resident;

import com.localaid.api.domain.enums.DisruptionType;
import com.localaid.api.domain.enums.Severity;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

public record CreateReportRequest(
        @NotNull(message = "Latitude is required")
        @DecimalMin(value = "-90.0", message = "Latitude must be >= -90")
        @DecimalMax(value = "90.0", message = "Latitude must be <= 90")
        BigDecimal latitude,

        @NotNull(message = "Longitude is required")
        @DecimalMin(value = "-180.0", message = "Longitude must be >= -180")
        @DecimalMax(value = "180.0", message = "Longitude must be <= 180")
        BigDecimal longitude,

        @Size(max = 255, message = "Address label must be at most 255 characters")
        String addressLabel,

        @NotNull(message = "Disruption type is required")
        DisruptionType disruptionType,

        @NotNull(message = "Severity is required")
        Severity severity,

        @Min(value = 1, message = "Affected people must be at least 1")
        @Max(value = 100000, message = "Affected people must be <= 100000")
        int affectedPeople,

        @Size(max = 2000, message = "Description must be at most 2000 characters")
        String description
) {
}
