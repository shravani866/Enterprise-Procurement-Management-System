package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.dto.UserSummaryResponse;
import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.service.AuthService;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class AuthUiController {

    private final UserRepository userRepository;
    private final AuthService authService;
    private final boolean demoCredentialsEnabled;

    public AuthUiController(
            UserRepository userRepository,
            AuthService authService,
            @Value("${procurement.security.demo-credentials-enabled:false}") boolean demoCredentialsEnabled
    ) {
        this.userRepository = userRepository;
        this.authService = authService;
        this.demoCredentialsEnabled = demoCredentialsEnabled;
    }

    @GetMapping("/login")
    public String loginPage(Authentication authentication, Model model) {
        if (authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:/";
        }
        model.addAttribute("demoCredentialsEnabled", demoCredentialsEnabled);
        if (demoCredentialsEnabled) {
            List<User> demoUsers = userRepository.findByActiveTrueOrderByFullNameAsc();
            model.addAttribute("demoUsers", demoUsers);
        }
        return "login";
    }

    @GetMapping("/ui/profile")
    @PreAuthorize("isAuthenticated()")
    public String profilePage(Authentication authentication, Model model) {
        UserSummaryResponse profile = authService.getCurrentUser(authentication.getName());
        model.addAttribute("profile", profile);
        return "profile";
    }
}
