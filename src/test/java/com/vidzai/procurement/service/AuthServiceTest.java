package com.vidzai.procurement.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
import com.vidzai.procurement.repository.DepartmentRepository;
import com.vidzai.procurement.repository.RoleRepository;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.security.JwtProperties;
import com.vidzai.procurement.security.JwtService;
import com.vidzai.procurement.security.ProcurementUserDetails;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private CurrentUserService currentUserService;

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private AuthService authService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(10);
        JwtProperties props = new JwtProperties();
        props.setSecret("auth-service-test-jwt-secret-minimum-32-bytes");
        props.setExpirationMs(3_600_000L);
        jwtService = new JwtService(props);

        authService = new AuthService(
                authenticationManager,
                userRepository,
                roleRepository,
                departmentRepository,
                passwordEncoder,
                jwtService,
                auditLogService,
                currentUserService
        );
    }

    @Test
    void loginIssuesValidJwtAndRecordsLoginAuditEvent() {
        Role role = new Role();
        role.setId(2L);
        role.setName(RoleName.PROCUREMENT_MANAGER);

        User user = new User();
        user.setId(2L);
        user.setUsername("proc.manager");
        user.setFullName("Priya Sharma");
        user.setPasswordHash(passwordEncoder.encode("Secret@123"));
        user.setActive(true);
        user.setRoles(Set.of(role));

        ProcurementUserDetails principal = new ProcurementUserDetails(user, true);
        when(authenticationManager.authenticate(any()))
                .thenReturn(new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
        when(userRepository.findByUsername("proc.manager")).thenReturn(Optional.of(user));

        AuthResponse response = authService.login(new LoginRequest("proc.manager", "Secret@123"));

        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresInSeconds()).isEqualTo(3600L);
        assertThat(response.username()).isEqualTo("proc.manager");
        assertThat(response.roles()).containsExactly("PROCUREMENT_MANAGER");
        assertThat(jwtService.extractUsername(response.token())).isEqualTo("proc.manager");
        verify(auditLogService).record(eq("USER"), eq(2L), eq(AuditAction.LOGIN), eq(user), any());
    }

    @Test
    void loginRejectsBadCredentialsAndRegisterHashesPasswordWithBCrypt() {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("admin", "wrong")))
                .isInstanceOf(BadCredentialsException.class);

        Department dept = new Department();
        dept.setId(1L);
        dept.setName("Information Technology");

        Role requesterRole = new Role();
        requesterRole.setId(4L);
        requesterRole.setName(RoleName.REQUESTER);

        User adminActor = new User();
        adminActor.setId(1L);
        adminActor.setUsername("admin");

        when(userRepository.existsByUsername("new.buyer")).thenReturn(false);
        when(userRepository.existsByEmail("new.buyer@vidzai.local")).thenReturn(false);
        when(departmentRepository.findById(1L)).thenReturn(Optional.of(dept));
        when(roleRepository.findByName(RoleName.REQUESTER)).thenReturn(Optional.of(requesterRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(99L);
            return u;
        });
        when(currentUserService.resolveActor("admin", "admin")).thenReturn(adminActor);

        UserSummaryResponse created = authService.registerUser(
                new UserCreateRequest("new.buyer", "new.buyer@vidzai.local", "StrongPass@1",
                        "New Buyer", 1L, Set.of(RoleName.REQUESTER)),
                "admin"
        );

        assertThat(created.id()).isEqualTo(99L);
        assertThat(created.username()).isEqualTo("new.buyer");
        assertThat(created.roles()).containsExactly("REQUESTER");
        verify(auditLogService).record(eq("USER"), eq(99L), eq(AuditAction.CREATE), eq(adminActor), any());

        when(userRepository.existsByUsername("new.buyer")).thenReturn(true);
        assertThatThrownBy(() -> authService.registerUser(
                new UserCreateRequest("new.buyer", "other@vidzai.local", "StrongPass@1",
                        "Duplicate", 1L, Set.of(RoleName.REQUESTER)),
                "admin"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("already exists");
    }
}
