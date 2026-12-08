package com.localaid.api.dto.admin;

import jakarta.validation.constraints.NotNull;

public record LinkReportRequest(
        @NotNull(message = "Target incident ID is required")
        Long targetIncidentId
) {
}
