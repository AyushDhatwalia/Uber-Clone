package com.uberclone.backend.service;

import com.uberclone.backend.dto.UserRegisterRequest;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.User;
import com.uberclone.backend.repository.UserRepository;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    public User register(UserRegisterRequest request) {
        userRepository.findByEmail(request.getEmail()).ifPresent(user -> {
            throw new IllegalArgumentException("User already exist");
        });
        User user = new User();
        user.setFullname(request.getFullname());
        user.setEmail(request.getEmail());
        user.setPassword(passwordEncoder.encode(request.getPassword()));
        return userRepository.save(user);
    }

    public User authenticate(String email, String password) {
        User user = userRepository.findByEmail(email)
                .orElseThrow(() -> new UnauthorizedException("Invalid email or password"));
        if (!passwordEncoder.matches(password, user.getPassword())) {
            throw new UnauthorizedException("Invalid email or password");
        }
        return user;
    }

    public Optional<User> findById(String id) {
        return userRepository.findById(id);
    }

    /**
     * Increments {@code tokenVersion} so that all previously issued refresh tokens
     * for this user become invalid immediately — no blocklist table required.
     */
    @Transactional
    public User incrementTokenVersion(String userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UnauthorizedException("User not found"));
        user.setTokenVersion(user.getTokenVersion() + 1);
        return userRepository.save(user);
    }
}
