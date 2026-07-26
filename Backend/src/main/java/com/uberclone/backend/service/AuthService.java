package com.uberclone.backend.service;

import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.model.User;
import com.uberclone.backend.repository.CaptainRepository;
import com.uberclone.backend.repository.UserRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final CaptainRepository captainRepository;

    public AuthService(UserRepository userRepository,
                       CaptainRepository captainRepository) {
        this.userRepository = userRepository;
        this.captainRepository = captainRepository;
    }

    public User getCurrentUser() {
        String id = extractSubjectId();
        return userRepository.findById(id)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
    }


    public Captain getCurrentCaptain() {
        String id = extractSubjectId();
        return captainRepository.findById(id)
                .orElseThrow(() -> new UnauthorizedException("Unauthorized"));
    }

    public String getCurrentSubjectId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()
                && auth.getPrincipal() instanceof String id) {
            return id;
        }
        return null;
    }
    

    private String extractSubjectId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()
                || !(auth.getPrincipal() instanceof String)) {
            throw new UnauthorizedException("Unauthorized");
        }
        return (String) auth.getPrincipal();
    }
}
