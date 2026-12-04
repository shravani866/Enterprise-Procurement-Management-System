package com.vidzai.procurement.service;

import com.vidzai.procurement.dto.AuthResponse;
import com.vidzai.procurement.dto.LoginRequest;
import com.vidzai.procurement.dto.UserCreateRequest;
import com.vidzai.procurement.dto.UserSummaryResponse;
import com.vidzai.procurement.entity.Department;
import com.vidzai.procurement.entity.Role;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.entity.enums.AuditAction;
import com.vidzai.procurement.entity.enums.RoleName;
import com.vidzai.procurement.exception.BusinessRuleException;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.RoleRepository;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.security.JwtService;
import com.vidzai.procurement.security.ProcurementUserDetails;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles credential authentication, JWT token issuance, authenticated user lookup,
 * and admin-authorized user registration with BCrypt password hashing.
 */
@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final DepartmentRepository departmentRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuditLogService auditLogService;
    private final CurrentUserService currentUserService;

    public AuthService(
            AuthenticationManager authenticationManager,
            UserRepository userRepository,
            RoleRepository roleRepository,
            DepartmentRepository departmentRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuditLogService auditLogService,
            CurrentUserService currentUserService
    ) {
        this.authenticationManager = authenticationManager;
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.departmentRepository = departmentRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.auditLogService = auditLogService;
        this.currentUserService = currentUserService;
    }

    /**
     * Authenticates credentials via Spring Security {@link AuthenticationManager}, generates
     * a signed HS256 JWT token, and logs an {@link AuditAction#LOGIN} event.
     */
    @Transactional
    public AuthResponse login(LoginRequest request) {
        String username = request.username().trim();
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(username, request.password())
        );

        ProcurementUserDetails principal = (ProcurementUserDetails) authentication.getPrincipal();
        User user = userRepository.findByUsername(principal.getUsername())
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + principal.getUsername()));

        String token = jwtService.generateToken(principal);
        auditLogService.record(
                "USER",
                user.getId(),
                AuditAction.LOGIN,
                user,
                "JWT login succeeded for " + user.getUsername()
        );

        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.getId(),
                user.getUsername(),
                user.getFullName(),
                principal.getRoleNames()
        );
    }

    /**
     * Returns profile and role summary for the currently authenticated principal.
     */
    @Transactional(readOnly = true)
    public UserSummaryResponse getCurrentUser(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + username));
        return toSummary(user);
    }

    /**
     * Registers a new active user account with a BCrypt-hashed password and assigned roles.
     */
    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public UserSummaryResponse registerUser(UserCreateRequest request, String actorUsername) {
        String normalizedUsername = request.username().trim().toLowerCase(Locale.ROOT);
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUsername(normalizedUsername)) {
            throw new BusinessRuleException("Username already exists: " + normalizedUsername);
        }
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new BusinessRuleException("Email already exists: " + normalizedEmail);
        }

        Department department = null;
        if (request.departmentId() != null) {
            department = departmentRepository.findById(request.departmentId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Department not found with id: " + request.departmentId()));
        }

        Set<Role> assignedRoles = new HashSet<>();
        for (RoleName roleName : request.roles()) {
            Role role = roleRepository.findByName(roleName)
                    .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleName));
            assignedRoles.add(role);
        }

        User user = new User();
        user.setUsername(normalizedUsername);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setDepartment(department);
        user.setActive(true);
        user.setRoles(assignedRoles);

        User saved = userRepository.save(user);
        User actor = currentUserService.resolveActor(actorUsername, "admin");
        auditLogService.record(
                "USER",
                saved.getId(),
                AuditAction.CREATE,
                actor,
                "Registered user " + saved.getUsername() + " with roles "
                        + saved.getRoles().stream().map(r -> r.getName().name()).sorted().toList()
        );

        return toSummary(saved);
    }

    private UserSummaryResponse toSummary(User user) {
        List<String> roles = user.getRoles().stream()
                .map(r -> r.getName().name())
                .sorted()
                .toList();
        return new UserSummaryResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getFullName(),
                user.getDepartment() != null ? user.getDepartment().getId() : null,
                user.getDepartment() != null ? user.getDepartment().getName() : null,
                user.isActive(),
                roles
        );
    }
}
