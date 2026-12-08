package com.localaid.api.controller;

import com.localaid.api.dto.provider.CreateWaterResourceRequest;
import com.localaid.api.dto.provider.UpdateWaterResourceRequest;
import com.localaid.api.dto.provider.WaterResourceResponse;
import com.localaid.api.security.CustomUserDetails;
import com.localaid.api.service.WaterResourceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/provider/resources")
public class ProviderResourceController {

    private final WaterResourceService waterResourceService;

    public ProviderResourceController(WaterResourceService waterResourceService) {
        this.waterResourceService = waterResourceService;
    }

    @PostMapping
    public ResponseEntity<WaterResourceResponse> createResource(
            @AuthenticationPrincipal CustomUserDetails principal,
            @Valid @RequestBody CreateWaterResourceRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(waterResourceService.createResource(principal.getId(), request));
    }

    @GetMapping
    public ResponseEntity<List<WaterResourceResponse>> myResources(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        return ResponseEntity.ok(waterResourceService.getProviderResources(principal.getId()));
    }

    @PatchMapping("/{id}")
    public ResponseEntity<WaterResourceResponse> updateResource(
            @AuthenticationPrincipal CustomUserDetails principal,
            @PathVariable Long id,
            @Valid @RequestBody UpdateWaterResourceRequest request
    ) {
        return ResponseEntity.ok(waterResourceService.updateResource(principal.getId(), id, request));
    }
}
