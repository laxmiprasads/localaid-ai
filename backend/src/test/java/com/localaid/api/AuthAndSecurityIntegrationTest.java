package com.localaid.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.localaid.api.domain.entity.User;
import com.localaid.api.domain.enums.Role;
import com.localaid.api.dto.auth.LoginRequest;
import com.localaid.api.dto.auth.RegisterRequest;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private AllocationRepository allocationRepository;

    @Autowired
    private AllocationRecommendationRepository recommendationRepository;

    @Autowired
    private AllocationBatchRepository batchRepository;

    @Autowired
    private ResidentReportRepository reportRepository;

    @Autowired
    private IncidentRepository incidentRepository;

    @Autowired
    private WaterResourceRepository resourceRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @BeforeEach
    void cleanDatabase() {
        allocationRepository.deleteAll();
        recommendationRepository.deleteAll();
        batchRepository.deleteAll();
        reportRepository.deleteAll();
        incidentRepository.deleteAll();
        resourceRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void registerResidentHashesPasswordWithBcryptAndIssuesJwt() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "Nina Patel",
                "Nina.Patel@example.com",
                "StrongPass123",
                Role.RESIDENT,
                "+1-555-0199"
        );

        MvcResult result = mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.email").value("nina.patel@example.com"))
                .andExpect(jsonPath("$.user.role").value("RESIDENT"))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();
        assertThat(token).isNotBlank();

        User saved = userRepository.findByEmailIgnoreCase("nina.patel@example.com").orElseThrow();
        assertThat(saved.getPasswordHash()).startsWith("$2");
        assertThat(saved.getPasswordHash()).isNotEqualTo("StrongPass123");
        assertThat(passwordEncoder.matches("StrongPass123", saved.getPasswordHash())).isTrue();

        mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("nina.patel@example.com"))
                .andExpect(jsonPath("$.role").value("RESIDENT"));
    }

    @Test
    void selfRegistrationAsAdminIsForbidden() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "Unauthorized Admin",
                "badadmin@example.com",
                "StrongPass123",
                Role.ADMIN,
                null
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isForbidden());

        assertThat(userRepository.existsByEmailIgnoreCase("badadmin@example.com")).isFalse();
    }

    @Test
    void duplicateEmailReturnsConflict() throws Exception {
        RegisterRequest req = new RegisterRequest(
                "Provider One",
                "tankers@example.com",
                "StrongPass123",
                Role.PROVIDER,
                null
        );

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isConflict());
    }

    @Test
    void loginRejectsBadPasswordAndAcceptsValidCredentials() throws Exception {
        User user = new User();
        user.setName("Demo Provider");
        user.setEmail("provider@example.com");
        user.setPasswordHash(passwordEncoder.encode("ProviderPass123"));
        user.setRole(Role.PROVIDER);
        userRepository.save(user);

        LoginRequest badReq = new LoginRequest("provider@example.com", "WrongPass");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(badReq)))
                .andExpect(status().isUnauthorized());

        LoginRequest goodReq = new LoginRequest("provider@example.com", "ProviderPass123");
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(goodReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.user.role").value("PROVIDER"));
    }

    @Test
    void roleBasedEndpointsEnforceJwtAuthorities() throws Exception {
        User resident = saveUser("Res", "res@example.com", Role.RESIDENT);
        User provider = saveUser("Prov", "prov@example.com", Role.PROVIDER);
        User admin = saveUser("Adm", "adm@example.com", Role.ADMIN);

        String residentJwt = jwtService.generateToken(resident);
        String providerJwt = jwtService.generateToken(provider);
        String adminJwt = jwtService.generateToken(admin);

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/resident/ping").header("Authorization", "Bearer " + residentJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/provider/ping").header("Authorization", "Bearer " + residentJwt))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/ping").header("Authorization", "Bearer " + residentJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/provider/ping").header("Authorization", "Bearer " + providerJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/ping").header("Authorization", "Bearer " + providerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/admin/ping").header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/resident/ping").header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isForbidden());
    }

    private User saveUser(String name, String email, Role role) {
        User user = new User();
        user.setName(name);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode("Password123!"));
        user.setRole(role);
        return userRepository.save(user);
    }
}
