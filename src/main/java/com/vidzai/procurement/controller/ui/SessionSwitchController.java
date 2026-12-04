package com.vidzai.procurement.controller.ui;

import com.vidzai.procurement.repository.UserRepository;
import com.vidzai.procurement.security.JwtProperties;
import com.vidzai.procurement.security.JwtService;
import com.vidzai.procurement.security.ProcurementUserDetailsService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.annotation.Profile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@Profile({"dev", "local", "test"})
@RequestMapping("/ui")
public class SessionSwitchController {

    private final UserRepository userRepository;
    private final ProcurementUserDetailsService userDetailsService;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;

    public SessionSwitchController(
            UserRepository userRepository,
            ProcurementUserDetailsService userDetailsService,
            JwtService jwtService,
            JwtProperties jwtProperties
    ) {
        this.userRepository = userRepository;
        this.userDetailsService = userDetailsService;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
    }

    @PostMapping("/switch-user")
    public String switchUser(
            @RequestParam String username,
            @RequestParam(required = false, defaultValue = "/") String returnTo,
            HttpSession session,
            HttpServletResponse response,
            RedirectAttributes redirectAttributes
    ) {
        userRepository.findByUsername(username).ifPresentOrElse(
                user -> {
                    session.setAttribute(UiSessionAdvice.SESSION_USER_KEY, user.getUsername());
                    UserDetails userDetails = userDetailsService.loadUserByUsername(user.getUsername());
                    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                            userDetails, null, userDetails.getAuthorities());
                    SecurityContext context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(auth);
                    SecurityContextHolder.setContext(context);
                    session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

                    String jwt = jwtService.generateToken(userDetails);
                    Cookie jwtCookie = new Cookie(jwtProperties.getCookieName(), jwt);
                    jwtCookie.setHttpOnly(true);
                    jwtCookie.setPath("/");
                    jwtCookie.setMaxAge((int) jwtService.getExpirationSeconds());
                    response.addCookie(jwtCookie);

                    redirectAttributes.addFlashAttribute("successMessage",
                            "Switched active user to " + user.getFullName() + " (" + user.getUsername() + ")");
                },
                () -> redirectAttributes.addFlashAttribute("errorMessage", "User not found: " + username)
        );
        String target = (returnTo != null && returnTo.startsWith("/") && !returnTo.startsWith("//"))
                ? returnTo
                : "/";
        return "redirect:" + target;
    }
}
