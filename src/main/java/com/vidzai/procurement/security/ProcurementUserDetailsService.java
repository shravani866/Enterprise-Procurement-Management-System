package com.vidzai.procurement.security;

import com.vidzai.procurement.entity.User;
import com.vidzai.procurement.repository.UserRepository;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Loads active procurement user accounts and roles from PostgreSQL/H2 for
 * BCrypt authentication and JWT principal hydration.
 */
@Service
public class ProcurementUserDetailsService implements UserDetailsService {

    static final Set<String> DEV_DEMO_PASSWORD_HASHES = Set.of(
            "$2a$10$TzGnm5USLs4.Dgy4IjISXez0m7i5xbE8WGhoLzNYcg2ghNgWkOkJC",
            "$2a$10$dXJ3SW6G7P50lGmMkkmwe.20cQQubK3.HZWzG3YB1tlRy.fqvM/BG"
    );

    private final UserRepository userRepository;
    private final boolean demoCredentialsEnabled;

    public ProcurementUserDetailsService(
            UserRepository userRepository,
            @Value("${procurement.security.demo-credentials-enabled:false}") boolean demoCredentialsEnabled
    ) {
        this.userRepository = userRepository;
        this.demoCredentialsEnabled = demoCredentialsEnabled;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("Username is required");
        }
        User user = userRepository.findByUsername(username.trim())
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        boolean credentialsAllowed = demoCredentialsEnabled
                || !DEV_DEMO_PASSWORD_HASHES.contains(user.getPasswordHash());
        return new ProcurementUserDetails(user, credentialsAllowed);
    }
}
