package com.localaid.api.dto.admin;

import com.localaid.api.domain.enums.DispatchStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateDispatchStatusRequest(
        @NotNull(message = "Dispatch status is required")
        DispatchStatus dispatchStatus
) {
}
