package com.uberclone.backend.service;

import com.uberclone.backend.dto.CaptainRegisterRequest;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.repository.CaptainRepository;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CaptainService {
    private final CaptainRepository captainRepository;
    private final PasswordEncoder passwordEncoder;

    public CaptainService(CaptainRepository captainRepository, PasswordEncoder passwordEncoder) {
        this.captainRepository = captainRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public Captain register(CaptainRegisterRequest request) {
        captainRepository.findByEmail(request.getEmail()).ifPresent(captain -> {
            throw new IllegalArgumentException("Captain already exist");
        });
        Captain captain = new Captain();
        captain.setFullname(request.getFullname());
        captain.setEmail(request.getEmail().toLowerCase());
        captain.setPassword(passwordEncoder.encode(request.getPassword()));
        captain.setVehicle(request.getVehicle());
        return captainRepository.save(captain);
    }

    public Captain authenticate(String email, String password) {
        Captain captain = captainRepository.findByEmail(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));
        if (!passwordEncoder.matches(password, captain.getPassword())) {
            throw new UnauthorizedException("Invalid email or password");
        }
        return captain;
    }

    public Optional<Captain> findById(String id) {
        return captainRepository.findById(id);
    }

    /**
     * Increments {@code tokenVersion} so that all previously issued refresh tokens
     * for this captain become invalid immediately — no blocklist table required.
     */
    @Transactional
    public Captain incrementTokenVersion(String captainId) {
        Captain captain = captainRepository.findById(captainId)
                .orElseThrow(() -> new UnauthorizedException("Captain not found"));
        captain.setTokenVersion(captain.getTokenVersion() + 1);
        return captainRepository.save(captain);
    }
}
