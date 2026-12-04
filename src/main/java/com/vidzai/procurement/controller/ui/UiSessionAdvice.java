package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.controller.HomeController;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.service.workflow.WorkflowAutomationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

@ControllerAdvice(
        basePackages = "com.vidzai.procurement.controller.ui",
        assignableTypes = HomeController.class
)
public class UiSessionAdvice {

    public static final String SESSION_USER_KEY = "activeUsername";
    private static final String DEFAULT_DEMO_USER = "requester.it";

    private final UserRepository userRepository;
    private final WorkflowAutomationService workflowAutomationService;
    private final boolean demoCredentialsEnabled;

    public UiSessionAdvice(
            UserRepository userRepository,
            WorkflowAutomationService workflowAutomationService,
            @Value("${procurement.security.demo-credentials-enabled:false}") boolean demoCredentialsEnabled
    ) {
        this.userRepository = userRepository;
        this.workflowAutomationService = workflowAutomationService;
        this.demoCredentialsEnabled = demoCredentialsEnabled;
    }

    @ModelAttribute
    public void populateUiSessionModel(Model model, HttpSession session, HttpServletRequest request) {
        List<User> activeUsers = demoCredentialsEnabled
                ? userRepository.findByActiveTrueOrderByFullNameAsc()
                : List.of();
        String activeUsername = resolveAuthenticatedOrSessionUsername(session, activeUsers);
        User activeUser = activeUsername != null
                ? userRepository.findByUsername(activeUsername).orElse(null)
                : null;

        int pendingCount = activeUser != null
                ? workflowAutomationService.getPendingInbox(activeUser.getUsername()).size()
                : 0;

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        boolean isAuthenticated = auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && !"anonymousUser".equals(auth.getPrincipal());

        Set<String> activeRoleNames;
        if (isAuthenticated) {
            activeRoleNames = auth.getAuthorities().stream()
                    .map(granted -> granted.getAuthority().startsWith("ROLE_")
                            ? granted.getAuthority().substring(5)
                            : granted.getAuthority())
                    .collect(Collectors.toSet());
        } else if (activeUser != null) {
            activeRoleNames = activeUser.getRoles().stream()
                    .map(role -> role.getName().name())
                    .collect(Collectors.toSet());
        } else {
            activeRoleNames = Set.of();
        }

        model.addAttribute("activeUsers", activeUsers);
        model.addAttribute("activeUsername", activeUsername);
        model.addAttribute("activeUser", activeUser);
        model.addAttribute("activeRoleNames", activeRoleNames);
        model.addAttribute("isAuthenticated", isAuthenticated);
        model.addAttribute("demoSwitcherEnabled", demoCredentialsEnabled);
        model.addAttribute("pendingApprovalCount", pendingCount);
        model.addAttribute("currentPath", request.getRequestURI());
    }

    public static String resolveActiveUsername(HttpSession session) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        Object attr = session != null ? session.getAttribute(SESSION_USER_KEY) : null;
        return attr instanceof String s && !s.isBlank() ? s : DEFAULT_DEMO_USER;
    }

    private String resolveAuthenticatedOrSessionUsername(HttpSession session, List<User> activeUsers) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && !(auth instanceof AnonymousAuthenticationToken)
                && !"anonymousUser".equals(auth.getPrincipal())) {
            return auth.getName();
        }
        if (!demoCredentialsEnabled) {
            return null;
        }
        String candidate = resolveActiveUsername(session);
        boolean exists = activeUsers.stream().anyMatch(u -> u.getUsername().equals(candidate));
        if (exists) {
            return candidate;
        }
        return activeUsers.isEmpty() ? DEFAULT_DEMO_USER : activeUsers.get(0).getUsername();
    }
}
