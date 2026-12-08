package com.localaid.api.controller;

import com.localaid.api.dto.resident.CreateReportRequest;
import com.localaid.api.dto.resident.NearbyResourceResponse;
import com.localaid.api.dto.resident.ResidentReportResponse;
import com.localaid.api.security.CustomUserDetails;
import com.localaid.api.service.ReportService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/resident")
public class ResidentController {

    private final ReportService reportService;

    public ResidentController(ReportService reportService) {
        this.reportService = reportService;
    }

    @PostMapping("/reports")
    public ResponseEntity<ResidentReportResponse> createReport(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody CreateReportRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(reportService.submitReport(principal.getId(), request));
    }

    @GetMapping("/reports")
    public ResponseEntity<List<ResidentReportResponse>> myReports(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(reportService.getMyReports(principal.getId()));
    }

    @GetMapping("/resources/nearby")
    public ResponseEntity<List<NearbyResourceResponse>> nearbyResources(
            @RequestParam(required = false) BigDecimal lat,
            @RequestParam(required = false) BigDecimal lon,
            @RequestParam(defaultValue = "15.0") double radiusKm
    ) {
        return ResponseEntity.ok(reportService.getNearbySafeResources(lat, lon, radiusKm));
    }
}
