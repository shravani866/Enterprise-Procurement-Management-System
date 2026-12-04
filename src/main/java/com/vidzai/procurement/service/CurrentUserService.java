package com.vidzai.procurement.service;

import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.exception.ResourceNotFoundException;
import com.vidzai.procurement.repository.UserRepository;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the acting {@link User} from the authenticated security context, falling back
 * to explicit/default actor usernames only for background system tasks or unauthenticated test flows.
 */
@Service
public class CurrentUserService {

    private final UserRepository userRepository;

    public CurrentUserService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /**
     * Resolves the acting user prioritizing an authenticated {@link SecurityContextHolder}
     * principal to prevent header spoofing, with fallback for unauthenticated system jobs.
     *
     * @param explicitUsername optional username supplied by unauthenticated dev/system callers
     * @param fallbackUsername fallback username when neither auth nor explicit override exists
     * @return active {@link User} entity
     */
    @Transactional(readOnly = true)
    public User resolveActor(String explicitUsername, String fallbackUsername) {
        String target = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken)
                && !"anonymousUser".equals(auth.getPrincipal())) {
            target = auth.getName();
        }
        if (target == null || target.isBlank()) {
            target = explicitUsername;
        }
        if (target == null || target.isBlank()) {
            target = fallbackUsername;
        }
        final String lookup = target;
        return userRepository.findByUsername(lookup)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + lookup));
    }
}
