package com.localaid.api;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RoleGuardTestController {

    @GetMapping("/api/resident/ping")
    public Map<String, String> residentPing() {
        return Map.of("role", "RESIDENT");
    }

    @GetMapping("/api/provider/ping")
    public Map<String, String> providerPing() {
        return Map.of("role", "PROVIDER");
    }

    @GetMapping("/api/admin/ping")
    public Map<String, String> adminPing() {
        return Map.of("role", "ADMIN");
    }
}
