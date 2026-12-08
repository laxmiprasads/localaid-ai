package com.localaid.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localaid.api.domain.entity.*;
import com.localaid.api.domain.enums.*;
import com.localaid.api.dto.admin.UpdateDispatchStatusRequest;
import com.localaid.api.dto.admin.VerifyIncidentRequest;
import com.localaid.api.dto.provider.UpdateWaterResourceRequest;
import com.localaid.api.repository.*;
import com.localaid.api.security.JwtService;
import com.localaid.api.service.ai.AiServiceClient;
import com.localaid.api.service.ai.AiServiceDtos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CoordinationIntegrationTest {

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
    private AllocationRecommendationRepository recommendationRepository;

    @Autowired
    private AllocationBatchRepository batchRepository;

    @Autowired
    private AllocationRepository allocationRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AiServiceClient aiServiceClient;

    private User provider;
    private String providerJwt;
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

        provider = createUser("Metro Tankers", "provider@localaid.dev", Role.PROVIDER);
        User admin = createUser("Admin Ops", "admin@localaid.dev", Role.ADMIN);

        providerJwt = jwtService.generateToken(provider);
        adminJwt = jwtService.generateToken(admin);

        // Default to fallback unless a test mocks AI output explicitly
        when(aiServiceClient.analyzeIntake(any())).thenReturn(Optional.empty());
        when(aiServiceClient.planCoordination(any())).thenReturn(Optional.empty());
    }

    @Test
    void contaminationIncidentBlocksApprovalUntilHumanVerificationThenApprovesAndResolves() throws Exception {
        Incident contaminated = saveIncident(
                "Contamination Alert - Sector 5",
                DisruptionType.CONTAMINATION,
                Severity.CRITICAL,
                1000,
                true,
                VerificationStatus.FLAGGED_SAFETY_HOLD
        );
        WaterResource depot = saveResource("Safe Bottled Depot", ResourceType.BOTTLED_DEPOT, 2000, 2000, true);

        MvcResult planRes = mockMvc.perform(post("/api/admin/coordination/plan")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceMode").value("HEURISTIC_FALLBACK"))
                .andExpect(jsonPath("$.recommendations.length()").value(1))
                .andExpect(jsonPath("$.recommendations[0].safetyFlags").value("HUMAN_SAFETY_VERIFICATION_REQUIRED"))
                .andReturn();

        Long recId = objectMapper.readTree(planRes.getResponse().getContentAsString())
                .get("recommendations").get(0).get("id").asLong();

        // Approval MUST fail while safety hold is active
        mockMvc.perform(post("/api/admin/recommendations/" + recId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isConflict());

        // Admin clears human verification
        mockMvc.perform(patch("/api/admin/incidents/" + contaminated.getId() + "/verify")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new VerifyIncidentRequest(VerificationStatus.VERIFIED, null, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requiresHumanVerification").value(false));

        // Now approval succeeds atomically
        MvcResult approveRes = mockMvc.perform(post("/api/admin/recommendations/" + recId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allocatedLiters").value(1000))
                .andExpect(jsonPath("$.dispatchStatus").value("APPROVED"))
                .andReturn();

        Long allocId = objectMapper.readTree(approveRes.getResponse().getContentAsString()).get("id").asLong();

        WaterResource updatedDepot = resourceRepository.findById(depot.getId()).orElseThrow();
        assertThat(updatedDepot.getAvailableLiters()).isEqualTo(1000);

        Incident updatedInc = incidentRepository.findById(contaminated.getId()).orElseThrow();
        assertThat(updatedInc.getAllocatedLiters()).isEqualTo(1000);
        assertThat(updatedInc.getStatus()).isEqualTo(IncidentStatus.ALLOCATED);

        // Marking DELIVERED resolves the fully allocated incident
        mockMvc.perform(patch("/api/admin/allocations/" + allocId + "/status")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateDispatchStatusRequest(DispatchStatus.DELIVERED))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dispatchStatus").value("DELIVERED"));

        assertThat(incidentRepository.findById(contaminated.getId()).orElseThrow().getStatus())
                .isEqualTo(IncidentStatus.RESOLVED);
    }

    @Test
    void approvalRevalidatesLiveInventoryAndSupersedesConflictingBatchRecommendations() throws Exception {
        Incident incA = saveIncident(
                "Outage Zone A", DisruptionType.NO_WATER, Severity.CRITICAL,
                4000, false, VerificationStatus.VERIFIED
        );
        Incident incB = saveIncident(
                "Outage Zone B", DisruptionType.NO_WATER, Severity.HIGH,
                3000, false, VerificationStatus.VERIFIED
        );
        WaterResource tanker = saveResource("Tanker Alpha", ResourceType.WATER_TANKER, 10000, 5000, true);

        // Mock Gemini/LangGraph returning two competing proposals from the same 5000L tanker
        when(aiServiceClient.planCoordination(any())).thenReturn(Optional.of(
                new AiServiceDtos.CoordinationPlanResultPayload(
                        List.of(
                                new AiServiceDtos.RecommendationProposalPayload(
                                        incA.getId(), tanker.getId(), 4000, 1.2, 95.0,
                                        "Priority 1: Critical outage A", null),
                                new AiServiceDtos.RecommendationProposalPayload(
                                        incB.getId(), tanker.getId(), 3000, 1.5, 80.0,
                                        "Priority 2: High outage B", null)
                        ),
                        "Batch generated with Gemini LangGraph.",
                        List.of("Dispatch Tanker Alpha to Zone A first."),
                        List.of("Zone B may need backup supply."),
                        List.of(),
                        List.of("Resource Discovery Agent (Gemini)", "Resource Matching Agent (Gemini)", "Coordination Agent (Gemini)"),
                        RecommendationSourceMode.GEMINI_LANGGRAPH
                )
        ));

        MvcResult planRes = mockMvc.perform(post("/api/admin/coordination/plan")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sourceMode").value("GEMINI_LANGGRAPH"))
                .andExpect(jsonPath("$.recommendations.length()").value(2))
                .andReturn();

        JsonNode recs = objectMapper.readTree(planRes.getResponse().getContentAsString()).get("recommendations");
        Long recAId = recs.get(0).get("id").asLong();
        Long recBId = recs.get(1).get("id").asLong();

        // Notice recB was clamped at persistence time to 1000L (5000 - 4000), wait: let's also verify stale inventory check:
        // Suppose provider drops tanker stock to 3500L before admin approves recA (4000L)
        mockMvc.perform(patch("/api/provider/resources/" + tanker.getId())
                        .header("Authorization", "Bearer " + providerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateWaterResourceRequest(3500, null, null, null, null, null))))
                .andExpect(status().isOk());

        // Live revalidation catches 3500 < 4000 and rejects approval
        mockMvc.perform(post("/api/admin/recommendations/" + recAId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isConflict());

        // Provider refills tanker to 4500L; admin approves recA for 4000L -> leaves 500L
        mockMvc.perform(patch("/api/provider/resources/" + tanker.getId())
                        .header("Authorization", "Bearer " + providerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateWaterResourceRequest(4500, null, null, null, null, null))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/admin/recommendations/" + recAId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allocatedLiters").value(4000));

        // recB (recommended 1000L) now exceeds remaining 500L and must have been marked SUPERSEDED
        AllocationRecommendation updatedRecB = recommendationRepository.findById(recBId).orElseThrow();
        assertThat(updatedRecB.getStatus()).isEqualTo(RecommendationStatus.SUPERSEDED);

        // Attempting to approve superseded recB must fail with 409 Conflict
        mockMvc.perform(post("/api/admin/recommendations/" + recBId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isConflict());
    }

    @Test
    void scarceResourceBlocksApprovingLowPriorityBeforeHighPriorityTask() throws Exception {
        Incident lowInc = saveIncident(
                "Minor Pressure Drop", DisruptionType.LOW_PRESSURE, Severity.LOW,
                1000, false, VerificationStatus.VERIFIED
        );
        Incident highInc = saveIncident(
                "Critical Outage", DisruptionType.NO_WATER, Severity.HIGH,
                3000, false, VerificationStatus.VERIFIED
        );
        WaterResource tanker = saveResource("Shared Tanker", ResourceType.WATER_TANKER, 5000, 4000, true);

        // Plan gives 3000 to highInc and 1000 to lowInc (= 4000 total)
        when(aiServiceClient.planCoordination(any())).thenReturn(Optional.of(
                new AiServiceDtos.CoordinationPlanResultPayload(
                        List.of(
                                new AiServiceDtos.RecommendationProposalPayload(
                                        highInc.getId(), tanker.getId(), 3000, 1.0, 88.0, "High priority", null),
                                new AiServiceDtos.RecommendationProposalPayload(
                                        lowInc.getId(), tanker.getId(), 1000, 0.8, 46.0, "Low priority", null)
                        ),
                        "Batch generated.",
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of("Resource Matching Agent"),
                        RecommendationSourceMode.GEMINI_LANGGRAPH
                )
        ));

        MvcResult planRes = mockMvc.perform(post("/api/admin/coordination/plan")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode recs = objectMapper.readTree(planRes.getResponse().getContentAsString()).get("recommendations");
        Long highRecId = recs.get(0).get("id").asLong();
        Long lowRecId = recs.get(1).get("id").asLong();

        // Tanker inventory drops to 3200 L (scarce: cannot fulfill both 3000 + 1000 = 4000)
        mockMvc.perform(patch("/api/provider/resources/" + tanker.getId())
                        .header("Authorization", "Bearer " + providerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new UpdateWaterResourceRequest(3200, null, null, null, null, null))))
                .andExpect(status().isOk());

        // Attempting to approve LOW priority first must be rejected with 409 Conflict
        mockMvc.perform(post("/api/admin/recommendations/" + lowRecId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isConflict());

        // Approving HIGH priority succeeds
        mockMvc.perform(post("/api/admin/recommendations/" + highRecId + "/approve")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.allocatedLiters").value(3000));
    }

    private User createUser(String name, String email, Role role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        return userRepository.save(user);
    }

    private Incident saveIncident(
            String title,
            DisruptionType type,
            Severity severity,
            int demandLiters,
            boolean requiresHumanVerification,
            VerificationStatus verificationStatus
    ) {
        Incident inc = new Incident();
        inc.setTitle(title);
        inc.setLatitude(new BigDecimal("12.971600"));
        inc.setLongitude(new BigDecimal("77.594600"));
        inc.setPrimaryType(type);
        inc.setSeverity(severity);
        inc.setEstimatedAffectedPeople(30);
        inc.setEstimatedDemandLiters(demandLiters);
        inc.setAllocatedLiters(0);
        inc.setRequiresHumanVerification(requiresHumanVerification);
        inc.setVerificationStatus(verificationStatus);
        inc.setStatus(IncidentStatus.OPEN);
        return incidentRepository.save(inc);
    }

    private WaterResource saveResource(
            String name,
            ResourceType type,
            int totalCapacity,
            int availableLiters,
            boolean safetyVerified
    ) {
        WaterResource res = new WaterResource();
        res.setProvider(provider);
        res.setName(name);
        res.setResourceType(type);
        res.setLatitude(new BigDecimal("12.972500"));
        res.setLongitude(new BigDecimal("77.595500"));
        res.setTotalCapacityLiters(totalCapacity);
        res.setAvailableLiters(availableLiters);
        res.setSafetyVerified(safetyVerified);
        res.setStatus(ResourceStatus.AVAILABLE);
        return resourceRepository.save(res);
    }
}
