package com.vidzai.procurement.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vidzai.procurement.dto.LoginRequest;
import com.vidzai.procurement.dto.UserCreateRequest;
import com.vidzai.procurement.entity.AuditLog;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.repository.AuditLogRepository;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.UserRepository;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class AuthControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DepartmentRepository departmentRepository;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Test
    void jwtLoginMeInvalidTokenAndLogoutFlowWorkEndToEnd() throws Exception {
        // 1. Valid login issues HS256 JWT and captures IP in AuditLog
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .header("X-Forwarded-For", "203.0.113.42, 10.0.0.1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("proc.manager", "Procurement@123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.username").value("proc.manager"))
                .andExpect(jsonPath("$.roles[0]").value("PROCUREMENT_MANAGER"))
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        String token = objectMapper.readTree(loginResult.getResponse().getContentAsString())
                .get("token").asText();

        User procManager = userRepository.findByUsername("proc.manager").orElseThrow();
        List<AuditLog> loginLogs = auditLogRepository
                .findByEntityTypeAndEntityIdOrderByCreatedAtDesc("USER", procManager.getId());
        assertThat(loginLogs).isNotEmpty();
        assertThat(loginLogs.get(0).getAction()).isEqualTo(AuditAction.LOGIN);
        assertThat(loginLogs.get(0).getIpAddress()).isEqualTo("203.0.113.42");

        // 2. /me succeeds with Bearer token
        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("proc.manager"))
                .andExpect(jsonPath("$.fullName").value("Priya Sharma"))
                .andExpect(jsonPath("$.roles[0]").value("PROCUREMENT_MANAGER"));

        // 3. Invalid password -> 401 JSON
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("proc.manager", "WrongPassword!"))))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        // 4. Missing or tampered JWT -> 401 JSON
        mockMvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer invalid.jwt.token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid JWT token"));

        // 5. API logout clears cookie
        mockMvc.perform(post("/api/v1/auth/logout")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(cookie().maxAge("PROCUREMENT_JWT", 0))
                .andExpect(jsonPath("$.message").value("Signed out cleanly"));
    }

    @Test
    void adminCanRegisterUserWithBCryptHashAndNonAdminIsForbidden() throws Exception {
        String adminToken = obtainToken("admin", "Procurement@123");
        String requesterToken = obtainToken("requester.it", "Procurement@123");
        Long itDeptId = departmentRepository.findByCode("IT").orElseThrow().getId();

        UserCreateRequest createRequest = new UserCreateRequest(
                "new.auditor",
                "new.auditor@vidzai-procurement.local",
                "StrongPass@2026",
                "Riya Sen",
                itDeptId,
                Set.of(RoleName.AUDITOR)
        );

        // Non-admin rejected with 403 JSON
        mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + requesterToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // Admin registers user -> 201 Created and BCrypt hash stored
        mockMvc.perform(post("/api/v1/auth/register")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.username").value("new.auditor"))
                .andExpect(jsonPath("$.roles[0]").value("AUDITOR"));

        User persisted = userRepository.findByUsername("new.auditor").orElseThrow();
        assertThat(persisted.getPasswordHash()).startsWith("$2a$10$");
        assertThat(passwordEncoder.matches("StrongPass@2026", persisted.getPasswordHash())).isTrue();

        // Newly registered user can authenticate and obtain a JWT
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                new LoginRequest("new.auditor", "StrongPass@2026"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("new.auditor"))
                .andExpect(jsonPath("$.roles[0]").value("AUDITOR"));
    }

    @Test
    void webFormLoginProfilePageAndLogoutCookieFlowWorkCleanly() throws Exception {
        // Form login issues HttpOnly JWT cookie and redirects to /
        MvcResult formLogin = mockMvc.perform(post("/login")
                        .param("username", "auditor")
                        .param("password", "Procurement@123"))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/"))
                .andExpect(cookie().exists("PROCUREMENT_JWT"))
                .andExpect(cookie().httpOnly("PROCUREMENT_JWT", true))
                .andReturn();

        Cookie jwtCookie = formLogin.getResponse().getCookie("PROCUREMENT_JWT");
        assertThat(jwtCookie).isNotNull();

        // Profile page renders authenticated user details via JWT cookie
        mockMvc.perform(get("/ui/profile").cookie(jwtCookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Kavita Nair")))
                .andExpect(content().string(containsString("auditor@vidzai-procurement.local")))
                .andExpect(content().string(containsString("AUDITOR")));

        // Form logout clears cookies and redirects to /login?logout
        mockMvc.perform(post("/logout").cookie(jwtCookie))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"))
                .andExpect(cookie().maxAge("PROCUREMENT_JWT", 0));
    }

    private String obtainToken(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest(username, password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }
}
