package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.HealthStatusResponse;
import com.vidzai.procurement.service.SystemHealthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/health")
@Tag(name = "System Health", description = "Environment connectivity and seeded master data diagnostics")
public class HealthController {

    private final SystemHealthService systemHealthService;

    public HealthController(SystemHealthService systemHealthService) {
        this.systemHealthService = systemHealthService;
    }

    @GetMapping
    @Operation(summary = "Check application and database health")
    public ResponseEntity<HealthStatusResponse> getHealth() {
        return ResponseEntity.ok(systemHealthService.getHealthStatus());
    }
}
