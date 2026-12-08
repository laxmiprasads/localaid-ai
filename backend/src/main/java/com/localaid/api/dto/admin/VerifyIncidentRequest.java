package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.Severity;
import com.localaid.api.domain.enums.VerificationStatus;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record VerifyIncidentRequest(
        @NotNull(message = "Verification status is required")
        VerificationStatus verificationStatus,

        Severity severity,

        @Min(value = 100, message = "Estimated demand must be at least 100 liters")
        @Max(value = 500000, message = "Estimated demand must be <= 500000 liters")
        Integer estimatedDemandLiters
) {
}
