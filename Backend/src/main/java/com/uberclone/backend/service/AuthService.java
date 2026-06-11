package com.uberclone.backend.service;

import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.model.User;
import com.uberclone.backend.repository.CaptainRepository;
import com.uberclone.backend.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * Resolves the currently authenticated principal from the Spring Security context.
 *
 * <p>The {@link com.uberclone.backend.filter.JwtAuthFilter} runs before every request
 * and stores the validated subject ID (entity UUID) as the principal of the
 * {@link org.springframework.security.authentication.UsernamePasswordAuthenticationToken}
 * in {@link SecurityContextHolder}. These helpers read that principal and perform
 * a lazy DB lookup to return the full domain object.
 *
 * <p>No {@code HttpServletRequest} is needed — the {@code SecurityContext} is
 * thread-local and accessible from any layer.
 */
@Service
public class AuthService {

    private final UserRepository userRepository;
    private final CaptainRepository captainRepository;

    public AuthService(UserRepository userRepository,
                       CaptainRepository captainRepository) {
        this.userRepository = userRepository;
        this.captainRepository = captainRepository;
    }

    /**
     * Returns the authenticated {@link User} for the current request.
     *
     * <p>The route must already be secured by {@code hasRole("USER")} in
     * {@link com.uberclone.backend.config.SecurityConfig}, so by the time this
     * method is called the principal is guaranteed to be present and valid.
     *
     * @throws UnauthorizedException if no authenticated principal is in the context
     *                               or if no user exists for the extracted ID
     */
    public User getCurrentUser() {
        String id = extractSubjectId();
        return userRepository.findById(id)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
    }

    /**
     * Returns the authenticated {@link Captain} for the current request.
     *
     * @throws UnauthorizedException if no authenticated principal is in the context
     *                               or if no captain exists for the extracted ID
     */
    public Captain getCurrentCaptain() {
        String id = extractSubjectId();
        return captainRepository.findById(id)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
    }

    /**
     * Returns the raw subject ID from the {@link SecurityContextHolder} without
     * a DB lookup. Useful for best-effort operations like logout where you only
     * need the ID.
     *
     * @return the subject ID, or {@code null} if the context is empty
     */
    public String getCurrentSubjectId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof String id) {
            return id;
        }
        return null;
    }

    // -------------------------------------------------------------------------

    private String extractSubjectId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof String)) {
            throw new UnauthorizedException("Unauthorized");
        }
        return (String) auth.getPrincipal();
    }
}
