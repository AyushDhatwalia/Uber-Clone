package com.uberclone.backend.controller;

import com.uberclone.backend.dto.UserAuthResponse;
import com.uberclone.backend.dto.LoginRequest;
import com.uberclone.backend.dto.UserRegisterRequest;
import com.uberclone.backend.dto.RefreshTokenClaims;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.filter.JwtAuthFilter;
import com.uberclone.backend.model.User;
import com.uberclone.backend.security.AppRole;
import com.uberclone.backend.service.AuthService;
import com.uberclone.backend.service.JwtService;
import com.uberclone.backend.service.UserService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/users")
public class UserController {

    private final UserService userService;
    private final JwtService jwtService;
    private final AuthService authService;
    private static final Logger log = LoggerFactory.getLogger(UserController.class);
    public UserController(UserService userService,
                          JwtService jwtService,
                          AuthService authService) {
        this.userService = userService;
        this.jwtService = jwtService;
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    UserAuthResponse register(@Valid @RequestBody UserRegisterRequest request,
                              HttpServletResponse response) {
        User user = userService.register(request);
        String accessToken  = jwtService.generateAccessToken(user.getId(), AppRole.ROLE_USER);
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getTokenVersion());
        response.addCookie(refreshCookie(refreshToken));
        return new UserAuthResponse(accessToken, user);
    }

    @PostMapping("/login")
    UserAuthResponse login(@Valid @RequestBody LoginRequest request,
                           HttpServletResponse response) {
        User user = userService.authenticate(request.getEmail(), request.getPassword());
        String accessToken  = jwtService.generateAccessToken(user.getId(), AppRole.ROLE_USER);
        String refreshToken = jwtService.generateRefreshToken(user.getId(), user.getTokenVersion());
        response.addCookie(refreshCookie(refreshToken));
        return new UserAuthResponse(accessToken, user);
    }

    // Protected by SecurityConfig — hasRole("USER") enforced before reaching here.
    @GetMapping("/profile")
    User profile() {
        return authService.getCurrentUser();
    }

    @PostMapping("/logout")
    String logout(HttpServletResponse response) {
        // SecurityContext already holds the subject ID — no re-parsing needed.
        try {
            String userId = authService.getCurrentSubjectId();
            if (userId != null) {
                userService.incrementTokenVersion(userId);
            }
        } catch (Exception e) {
            log.error("Failed to invalidate refresh token",e);
        }
        Cookie expired = refreshCookie("");
        expired.setMaxAge(0);
        response.addCookie(expired);
        return "Logged Out";
    }

    @PostMapping("/refresh")
    UserAuthResponse refresh(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            HttpServletResponse response) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new UnauthorizedException("Refresh token missing");
        }
        RefreshTokenClaims claims = jwtService.parseRefreshToken(refreshToken);
        User user = userService.findById(claims.subjectId())
                .orElseThrow(() -> new UnauthorizedException("User not found"));

        if (claims.tokenVersion() != user.getTokenVersion()) {
            throw new UnauthorizedException("Refresh token has been invalidated");
        }

        String newAccessToken  = jwtService.generateAccessToken(user.getId(), AppRole.ROLE_USER);
        String newRefreshToken = jwtService.generateRefreshToken(user.getId(), user.getTokenVersion());
        response.addCookie(refreshCookie(newRefreshToken));
        return new UserAuthResponse(newAccessToken, user);
    }

    private Cookie refreshCookie(String token) {
        Cookie cookie = new Cookie("refresh_token", token);
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        return cookie;
    }
}
