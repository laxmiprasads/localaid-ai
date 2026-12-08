package com.localaid.api.dto.admin;

import com.localaid.api.dto.resident.ResidentReportResponse;

import java.util.List;

public record IncidentDetailResponse(
        IncidentSummaryResponse incident,
        List<ResidentReportResponse> reports
) {
}
