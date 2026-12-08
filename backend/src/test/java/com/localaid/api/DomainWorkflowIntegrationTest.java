package com.localaid.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localaid.api.domain.entity.Incident;
import com.localaid.api.domain.entity.ResidentReport;
import com.localaid.api.domain.entity.User;
import com.localaid.api.domain.enums.*;
import com.localaid.api.dto.admin.LinkReportRequest;
import com.localaid.api.dto.admin.VerifyIncidentRequest;
import com.localaid.api.dto.provider.CreateWaterResourceRequest;
import com.localaid.api.dto.provider.UpdateWaterResourceRequest;
import com.localaid.api.dto.resident.CreateReportRequest;
import com.localaid.api.repository.AllocationBatchRepository;
import com.localaid.api.repository.AllocationRecommendationRepository;
import com.localaid.api.repository.AllocationRepository;
import com.localaid.api.repository.IncidentRepository;
import com.localaid.api.repository.ResidentReportRepository;
import com.localaid.api.repository.UserRepository;
import com.localaid.api.repository.WaterResourceRepository;
import com.localaid.api.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DomainWorkflowIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private ResidentReportRepository reportRepository;

    @Autowired
    private WaterResourceRepository resourceRepository;

    @Autowired
    private AllocationRepository allocationRepository;

    @Autowired
    private AllocationRecommendationRepository recommendationRepository;

    @Autowired
    private AllocationBatchRepository batchRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private String resident1Jwt;
    private String resident2Jwt;
    private String provider1Jwt;
    private String provider2Jwt;
    private String adminJwt;

    @BeforeEach
    void setup() {
        allocationRepository.deleteAll();
        recommendationRepository.deleteAll();
        batchRepository.deleteAll();
        reportRepository.deleteAll();
        incidentRepository.deleteAll();
        resourceRepository.deleteAll();
        userRepository.deleteAll();

        resident1Jwt = jwtService.generateToken(createUser("Res One", "res1@localaid.dev", Role.RESIDENT));
        resident2Jwt = jwtService.generateToken(createUser("Res Two", "res2@localaid.dev", Role.RESIDENT));
        provider1Jwt = jwtService.generateToken(createUser("Prov One", "prov1@localaid.dev", Role.PROVIDER));
        provider2Jwt = jwtService.generateToken(createUser("Prov Two", "prov2@localaid.dev", Role.PROVIDER));
        adminJwt = jwtService.generateToken(createUser("Admin One", "admin1@localaid.dev", Role.ADMIN));
    }

    @Test
    void duplicateReportsGroupIntoPrimaryIncidentWhilePreservingOriginals() throws Exception {
        CreateReportRequest first = new CreateReportRequest(
                new BigDecimal("12.971600"),
                new BigDecimal("77.594600"),
                "Oak Street Block A",
                DisruptionType.NO_WATER,
                Severity.MEDIUM,
                10,
                "No tap water since 6 AM"
        );

        MvcResult r1 = mockMvc.perform(post("/api/resident/reports")
                        .header("Authorization", "Bearer " + resident1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(first)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.duplicate").value(false))
                .andExpect(jsonPath("$.incidentId").isNumber())
                .andReturn();

        Long incidentId = objectMapper.readTree(r1.getResponse().getContentAsString()).get("incidentId").asLong();

        // ~110m away, same disruption type -> should auto-link as duplicate
        CreateReportRequest second = new CreateReportRequest(
                new BigDecimal("12.972400"),
                new BigDecimal("77.595000"),
                "Oak Street Block B",
                DisruptionType.NO_WATER,
                Severity.HIGH,
                5,
                "Our apartment building also has dry taps"
        );

        mockMvc.perform(post("/api/resident/reports")
                        .header("Authorization", "Bearer " + resident2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(second)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.duplicate").value(true))
                .andExpect(jsonPath("$.incidentId").value(incidentId));

        // Both original reports are preserved in the database
        List<ResidentReport> allReports = reportRepository.findByIncidentIdOrderByCreatedAtAsc(incidentId);
        assertThat(allReports).hasSize(2);
        assertThat(allReports.get(0).isDuplicate()).isFalse();
        assertThat(allReports.get(1).isDuplicate()).isTrue();

        Incident incident = incidentRepository.findById(incidentId).orElseThrow();
        assertThat(incident.getEstimatedAffectedPeople()).isEqualTo(15);
        assertThat(incident.getSeverity()).isEqualTo(Severity.HIGH);

        // Admin detail view returns both linked reports
        mockMvc.perform(get("/api/admin/incidents/" + incidentId)
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incident.reportCount").value(2))
                .andExpect(jsonPath("$.reports.length()").value(2));
    }

    @Test
    void contaminationCueTriggersSafetyHoldAndAdminVerificationClearsIt() throws Exception {
        CreateReportRequest suspiciousReport = new CreateReportRequest(
                new BigDecimal("12.980000"),
                new BigDecimal("77.600000"),
                "Maple Lane",
                DisruptionType.LOW_PRESSURE,
                Severity.LOW,
                8,
                "Water pressure is low and the water looks brown with a chemical smell"
        );

        MvcResult result = mockMvc.perform(post("/api/resident/reports")
                        .header("Authorization", "Bearer " + resident1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(suspiciousReport)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requiresHumanVerification").value(true))
                .andExpect(jsonPath("$.incidentVerificationStatus").value("FLAGGED_SAFETY_HOLD"))
                // Raw resident submission preserved verbatim
                .andExpect(jsonPath("$.disruptionType").value("LOW_PRESSURE"))
                .andReturn();

        Long incidentId = objectMapper.readTree(result.getResponse().getContentAsString()).get("incidentId").asLong();

        // Admin manually verifies the flagged incident
        VerifyIncidentRequest verifyReq = new VerifyIncidentRequest(
                VerificationStatus.VERIFIED,
                Severity.CRITICAL,
                600
        );

        mockMvc.perform(patch("/api/admin/incidents/" + incidentId + "/verify")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(verifyReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verificationStatus").value("VERIFIED"))
                .andExpect(jsonPath("$.requiresHumanVerification").value(false))
                .andExpect(jsonPath("$.severity").value("CRITICAL"))
                .andExpect(jsonPath("$.estimatedDemandLiters").value(600));
    }

    @Test
    void providerResourceOwnershipCapacityValidationAndResidentSafetyFilter() throws Exception {
        CreateWaterResourceRequest safeTanker = new CreateWaterResourceRequest(
                "East Zone Tanker #1",
                ResourceType.WATER_TANKER,
                new BigDecimal("12.972000"),
                new BigDecimal("77.596000"),
                10000,
                8000,
                true,
                null
        );

        MvcResult createdRes = mockMvc.perform(post("/api/provider/resources")
                        .header("Authorization", "Bearer " + provider1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(safeTanker)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.availableLiters").value(8000))
                .andReturn();

        Long tankerId = objectMapper.readTree(createdRes.getResponse().getContentAsString()).get("id").asLong();

        CreateWaterResourceRequest unverifiedBorehole = new CreateWaterResourceRequest(
                "Unverified Borehole",
                ResourceType.BOREHOLE,
                new BigDecimal("12.972100"),
                new BigDecimal("77.596100"),
                5000,
                5000,
                false,
                null
        );

        mockMvc.perform(post("/api/provider/resources")
                        .header("Authorization", "Bearer " + provider1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(unverifiedBorehole)))
                .andExpect(status().isCreated());

        // Resident nearby resources only exposes safety-verified water sources
        mockMvc.perform(get("/api/resident/resources/nearby?lat=12.9716&lon=77.5946&radiusKm=10")
                        .header("Authorization", "Bearer " + resident1Jwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("East Zone Tanker #1"));

        // Another provider cannot edit Provider 1's resource
        UpdateWaterResourceRequest tamperAttempt = new UpdateWaterResourceRequest(
                1000, null, null, null, null, null);
        mockMvc.perform(patch("/api/provider/resources/" + tankerId)
                        .header("Authorization", "Bearer " + provider2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(tamperAttempt)))
                .andExpect(status().isForbidden());

        // Exceeding total capacity is rejected
        UpdateWaterResourceRequest overCapacity = new UpdateWaterResourceRequest(
                12000, null, null, null, null, null);
        mockMvc.perform(patch("/api/provider/resources/" + tankerId)
                        .header("Authorization", "Bearer " + provider1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(overCapacity)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminCanManuallyLinkReportToAnotherIncident() throws Exception {
        CreateReportRequest reportA = new CreateReportRequest(
                new BigDecimal("12.971600"),
                new BigDecimal("77.594600"),
                "Zone 1",
                DisruptionType.NO_WATER,
                Severity.MEDIUM,
                10,
                "Dry tap"
        );
        CreateReportRequest reportB = new CreateReportRequest(
                new BigDecimal("12.995000"),
                new BigDecimal("77.620000"),
                "Zone 2",
                DisruptionType.PIPE_BURST,
                Severity.HIGH,
                12,
                "Pipe burst down the road"
        );

        JsonNode resA = objectMapper.readTree(mockMvc.perform(post("/api/resident/reports")
                        .header("Authorization", "Bearer " + resident1Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reportA)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        JsonNode resB = objectMapper.readTree(mockMvc.perform(post("/api/resident/reports")
                        .header("Authorization", "Bearer " + resident2Jwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(reportB)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());

        Long incidentAId = resA.get("incidentId").asLong();
        Long reportBId = resB.get("id").asLong();

        mockMvc.perform(post("/api/admin/reports/" + reportBId + "/link")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LinkReportRequest(incidentAId))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.incidentId").value(incidentAId))
                .andExpect(jsonPath("$.duplicate").value(true));

        Incident updatedA = incidentRepository.findById(incidentAId).orElseThrow();
        assertThat(updatedA.getEstimatedAffectedPeople()).isEqualTo(22);
    }

    private User createUser(String name, String email, Role role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        return userRepository.save(user);
    }
}
