package com.vidzai.procurement.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.vidzai.procurement.entity.Role;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.repository.UserRepository;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.CredentialsExpiredException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class JwtSecurityCoreTest {

    private static final String TEST_SECRET = "unit-test-jwt-secret-key-at-least-32-bytes-long";
    private static final String SYNCED_DEMO_HASH =
            "$2a$10$TzGnm5USLs4.Dgy4IjISXez0m7i5xbE8WGhoLzNYcg2ghNgWkOkJC";

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void jwtServiceGeneratesParsesValidatesAndDetectsExpiredOrTamperedTokens() {
        JwtProperties props = new JwtProperties();
        props.setSecret(TEST_SECRET);
        props.setExpirationMs(60_000L);

        Instant issuedAt = Instant.parse("2026-12-04T10:00:00Z");
        JwtService issuer = new JwtService(props, Clock.fixed(issuedAt, ZoneOffset.UTC));
        JwtService futureValidator = new JwtService(props, Clock.fixed(issuedAt.plusSeconds(120), ZoneOffset.UTC));

        User user = buildUser(1L, "proc.manager", SYNCED_DEMO_HASH, true, RoleName.PROCUREMENT_MANAGER);
        ProcurementUserDetails details = new ProcurementUserDetails(user, true);

        String token = issuer.generateToken(details);
        assertThat(issuer.extractUsername(token)).isEqualTo("proc.manager");
        assertThat(issuer.extractRoles(token)).containsExactly("ROLE_PROCUREMENT_MANAGER");
        assertThat(issuer.isTokenValid(token, details)).isTrue();
        assertThat(issuer.getExpirationSeconds()).isEqualTo(60L);

        // Expired relative to future clock
        assertThat(futureValidator.isTokenValid(token, details)).isFalse();
        assertThatThrownBy(() -> futureValidator.parseClaims(token))
                .isInstanceOf(ExpiredJwtException.class);

        // Tampered token rejected
        String tampered = token.substring(0, token.length() - 4) + "ABCD";
        assertThat(issuer.isTokenValid(tampered, details)).isFalse();
        assertThatThrownBy(() -> issuer.parseClaims(tampered))
                .isInstanceOf(JwtException.class);

        // Weak secret (<32 bytes) rejected fast
        JwtProperties weakProps = new JwtProperties();
        weakProps.setSecret("too-short");
        assertThatThrownBy(() -> new JwtService(weakProps))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void userDetailsAndBCryptRestrictDemoCredentialsToNonProductionProfiles() {
        UserRepository userRepo = mock(UserRepository.class);
        User admin = buildUser(1L, "admin", SYNCED_DEMO_HASH, true, RoleName.ADMIN);
        User inactive = buildUser(2L, "old.user", SYNCED_DEMO_HASH, false, RoleName.REQUESTER);

        when(userRepo.findByUsername("admin")).thenReturn(Optional.of(admin));
        when(userRepo.findByUsername("old.user")).thenReturn(Optional.of(inactive));
        when(userRepo.findByUsername("missing")).thenReturn(Optional.empty());

        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
        assertThat(encoder.matches("Procurement@123", SYNCED_DEMO_HASH)).isTrue();

        // Dev/test mode allows synced demo credentials and authenticates via DaoAuthenticationProvider
        ProcurementUserDetailsService devService = new ProcurementUserDetailsService(userRepo, true);
        DaoAuthenticationProvider devProvider = new DaoAuthenticationProvider();
        devProvider.setUserDetailsService(devService);
        devProvider.setPasswordEncoder(encoder);

        Authentication auth = devProvider.authenticate(
                new UsernamePasswordAuthenticationToken("admin", "Procurement@123"));
        assertThat(auth.isAuthenticated()).isTrue();
        assertThat(auth.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");

        assertThatThrownBy(() -> devProvider.authenticate(
                new UsernamePasswordAuthenticationToken("admin", "WrongPassword")))
                .isInstanceOf(BadCredentialsException.class);

        // Production mode rejects accounts still carrying default demo BCrypt hash
        ProcurementUserDetailsService prodService = new ProcurementUserDetailsService(userRepo, false);
        DaoAuthenticationProvider prodProvider = new DaoAuthenticationProvider();
        prodProvider.setUserDetailsService(prodService);
        prodProvider.setPasswordEncoder(encoder);

        UserDetails prodAdmin = prodService.loadUserByUsername("admin");
        assertThat(prodAdmin.isCredentialsNonExpired()).isFalse();
        assertThatThrownBy(() -> prodProvider.authenticate(
                new UsernamePasswordAuthenticationToken("admin", "Procurement@123")))
                .isInstanceOf(CredentialsExpiredException.class);

        // Inactive and missing users
        assertThat(devService.loadUserByUsername("old.user").isEnabled()).isFalse();
        assertThatThrownBy(() -> devService.loadUserByUsername("missing"))
                .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void jwtFilterAndErrorHandlersProduceConsistent401And403JsonResponses() throws Exception {
        JwtProperties props = new JwtProperties();
        props.setSecret(TEST_SECRET);
        props.setExpirationMs(60_000L);

        Instant now = Instant.now();
        JwtService jwtService = new JwtService(props, Clock.fixed(now, ZoneOffset.UTC));
        JwtService expiredIssuer = new JwtService(props, Clock.fixed(now.minusSeconds(300), ZoneOffset.UTC));

        UserRepository userRepo = mock(UserRepository.class);
        User requester = buildUser(4L, "requester.it", SYNCED_DEMO_HASH, true, RoleName.REQUESTER);
        when(userRepo.findByUsername("requester.it")).thenReturn(Optional.of(requester));

        ProcurementUserDetailsService uds = new ProcurementUserDetailsService(userRepo, true);
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, uds, props);
        FilterChain chain = mock(FilterChain.class);

        // 1. Valid Bearer token populates SecurityContextHolder
        String validToken = jwtService.generateToken(uds.loadUserByUsername("requester.it"));
        MockHttpServletRequest validReq = new MockHttpServletRequest("GET", "/api/v1/requisitions");
        validReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + validToken);
        filter.doFilter(validReq, new MockHttpServletResponse(), chain);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
        assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("requester.it");

        // 2. Expired Bearer token triggers 401 ApiError with expiration message
        SecurityContextHolder.clearContext();
        String expiredToken = expiredIssuer.generateToken(uds.loadUserByUsername("requester.it"));
        MockHttpServletRequest expiredReq = new MockHttpServletRequest("GET", "/api/v1/requisitions");
        expiredReq.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + expiredToken);
        MockHttpServletResponse expiredRes = new MockHttpServletResponse();
        filter.doFilter(expiredReq, expiredRes, chain);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        RestAuthenticationEntryPoint entryPoint = new RestAuthenticationEntryPoint(mapper);
        entryPoint.commence(expiredReq, expiredRes, new BadCredentialsException("Unauthorized"));
        assertThat(expiredRes.getStatus()).isEqualTo(401);
        JsonNode err401 = mapper.readTree(expiredRes.getContentAsString());
        assertThat(err401.get("status").asInt()).isEqualTo(401);
        assertThat(err401.get("message").asText()).contains("expired");
        assertThat(err401.get("path").asText()).isEqualTo("/api/v1/requisitions");

        // 3. AccessDeniedHandler emits 403 ApiError JSON
        MockHttpServletRequest deniedReq = new MockHttpServletRequest("POST", "/api/v1/departments");
        MockHttpServletResponse deniedRes = new MockHttpServletResponse();
        new RestAccessDeniedHandler(mapper).handle(deniedReq, deniedRes, new AccessDeniedException("Forbidden"));
        assertThat(deniedRes.getStatus()).isEqualTo(403);
        JsonNode err403 = mapper.readTree(deniedRes.getContentAsString());
        assertThat(err403.get("status").asInt()).isEqualTo(403);
        assertThat(err403.get("error").asText()).isEqualTo("Forbidden");
        assertThat(err403.get("path").asText()).isEqualTo("/api/v1/departments");
    }

    private User buildUser(Long id, String username, String hash, boolean active, RoleName roleName) {
        Role role = new Role();
        role.setId(id);
        role.setName(roleName);

        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setEmail(username + "@vidzai-procurement.local");
        user.setFullName(username);
        user.setPasswordHash(hash);
        user.setActive(active);
        user.setRoles(Set.of(role));
        return user;
    }
}
