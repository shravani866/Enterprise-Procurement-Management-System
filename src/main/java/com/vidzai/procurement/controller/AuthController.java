package com.vidzai.procurement.controller;

import com.vidzai.procurement.dto.AuthResponse;
import com.vidzai.procurement.dto.LoginRequest;
import com.vidzai.procurement.dto.UserCreateRequest;
import com.vidzai.procurement.dto.UserSummaryResponse;
import com.vidzai.procurement.security.JwtProperties;
import com.vidzai.procurement.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "JWT login, logout, current user profile, and admin-authorized user registration")
public class AuthController {

    private final AuthService authService;
    private final JwtProperties jwtProperties;

    public AuthController(AuthService authService, JwtProperties jwtProperties) {
        this.authService = authService;
        this.jwtProperties = jwtProperties;
    }

    @PostMapping("/login")
    @Operation(summary = "Authenticate with username and password to obtain a JWT bearer token")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    @PostMapping("/logout")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Clear browser JWT cookie for the authenticated session")
    public ResponseEntity<Map<String, String>> logout(HttpServletResponse response) {
        Cookie expiredCookie = new Cookie(jwtProperties.getCookieName(), "");
        expiredCookie.setHttpOnly(true);
        expiredCookie.setPath("/");
        expiredCookie.setMaxAge(0);
        response.addCookie(expiredCookie);
        return ResponseEntity.ok(Map.of("message", "Signed out cleanly"));
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Retrieve the currently authenticated user profile and roles")
    public ResponseEntity<UserSummaryResponse> me(Authentication authentication) {
        return ResponseEntity.ok(authService.getCurrentUser(authentication.getName()));
    }

    @PostMapping("/register")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Register a new user account with BCrypt-hashed password and roles (ADMIN only)")
    public ResponseEntity<UserSummaryResponse> register(
            @Valid @RequestBody UserCreateRequest request,
            Authentication authentication
    ) {
        String actor = authentication != null ? authentication.getName() : null;
        UserSummaryResponse created = authService.registerUser(request, actor);
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/auth/me")
                .build()
                .toUri();
        return ResponseEntity.created(location).body(created);
    }
}
