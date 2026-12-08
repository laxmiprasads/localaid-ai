package com.localaid.api.controller;

import com.localaid.api.domain.enums.IncidentStatus;
import com.localaid.api.domain.enums.VerificationStatus;
import com.localaid.api.dto.admin.*;
import com.localaid.api.dto.provider.WaterResourceResponse;
import com.localaid.api.dto.resident.ResidentReportResponse;
import com.localaid.api.security.CustomUserDetails;
import com.localaid.api.service.CoordinationService;
import com.localaid.api.service.IncidentAdminService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final IncidentAdminService incidentAdminService;
    private final CoordinationService coordinationService;

    public AdminController(
            IncidentAdminService incidentAdminService,
            CoordinationService coordinationService
    ) {
        this.incidentAdminService = incidentAdminService;
        this.coordinationService = coordinationService;
    }

    @GetMapping("/incidents")
    public ResponseEntity<List<IncidentSummaryResponse>> listIncidents(
            @RequestParam(required = false) IncidentStatus status,
            @RequestParam(required = false) VerificationStatus verificationStatus
    ) {
        return ResponseEntity.ok(incidentAdminService.listIncidents(status, verificationStatus));
    }

    @GetMapping("/incidents/{id}")
    public ResponseEntity<IncidentDetailResponse> getIncidentDetail(@PathVariable Long id) {
        return ResponseEntity.ok(incidentAdminService.getIncidentDetail(id));
    }

    @PatchMapping("/incidents/{id}/verify")
    public ResponseEntity<IncidentSummaryResponse> verifyIncident(
            @PathVariable Long id,
            @Valid @RequestBody VerifyIncidentRequest request
    ) {
        return ResponseEntity.ok(incidentAdminService.verifyIncident(id, request));
    }

    @GetMapping("/reports")
    public ResponseEntity<List<ResidentReportResponse>> listAllReports() {
        return ResponseEntity.ok(incidentAdminService.listAllReports());
    }

    @PostMapping("/reports/{reportId}/link")
    public ResponseEntity<ResidentReportResponse> linkReport(
            @PathVariable Long reportId,
            @Valid @RequestBody LinkReportRequest request
    ) {
        return ResponseEntity.ok(incidentAdminService.linkReportToIncident(reportId, request.targetIncidentId()));
    }

    @GetMapping("/resources")
    public ResponseEntity<List<WaterResourceResponse>> listAllResources() {
        return ResponseEntity.ok(incidentAdminService.listAllResources());
    }

    @PostMapping("/coordination/plan")
    public ResponseEntity<CoordinationPlanResponse> generateCoordinationPlan(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(coordinationService.generatePlan(principal.getId()));
    }

    @GetMapping("/coordination/latest")
    public ResponseEntity<CoordinationPlanResponse> latestCoordinationPlan() {
        return ResponseEntity.ok(coordinationService.getLatestPlan());
    }

    @PostMapping("/recommendations/{id}/approve")
    public ResponseEntity<AllocationViewResponse> approveRecommendation(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id,
            @RequestBody(required = false) @Valid ApproveRecommendationRequest request
    ) {
        return ResponseEntity.ok(coordinationService.approveRecommendation(principal.getId(), id, request));
    }

    @PostMapping("/recommendations/{id}/reject")
    public ResponseEntity<RecommendationViewResponse> rejectRecommendation(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id
    ) {
        return ResponseEntity.ok(coordinationService.rejectRecommendation(principal.getId(), id));
    }

    @GetMapping("/allocations")
    public ResponseEntity<List<AllocationViewResponse>> listAllocations() {
        return ResponseEntity.ok(coordinationService.listAllocations());
    }

    @PatchMapping("/allocations/{id}/status")
    public ResponseEntity<AllocationViewResponse> updateDispatchStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateDispatchStatusRequest request
    ) {
        return ResponseEntity.ok(coordinationService.updateDispatchStatus(id, request.dispatchStatus()));
    }
}
