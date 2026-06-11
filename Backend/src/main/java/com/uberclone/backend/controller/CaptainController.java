package com.uberclone.backend.controller;

import com.uberclone.backend.dto.CaptainAuthResponse;
import com.uberclone.backend.dto.CaptainRegisterRequest;
import com.uberclone.backend.dto.LoginRequest;
import com.uberclone.backend.dto.RefreshTokenClaims;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.model.Captain;
import com.uberclone.backend.security.AppRole;
import com.uberclone.backend.service.AuthService;
import com.uberclone.backend.service.CaptainService;
import com.uberclone.backend.service.JwtService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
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
@RequestMapping("/captains")
public class CaptainController {

    private final CaptainService captainService;
    private final JwtService jwtService;
    private final AuthService authService;

    public CaptainController(CaptainService captainService,
                             JwtService jwtService,
                             AuthService authService) {
        this.captainService = captainService;
        this.jwtService = jwtService;
        this.authService = authService;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    CaptainAuthResponse register(@Valid @RequestBody CaptainRegisterRequest request,
                                 HttpServletResponse response) {
        Captain captain = captainService.register(request);
        String accessToken  = jwtService.generateAccessToken(captain.getId(), AppRole.ROLE_CAPTAIN);
        String refreshToken = jwtService.generateRefreshToken(captain.getId(), captain.getTokenVersion());
        response.addCookie(refreshCookie(refreshToken));
        return new CaptainAuthResponse(accessToken, captain);
    }

    @PostMapping("/login")
    CaptainAuthResponse login(@Valid @RequestBody LoginRequest request,
                              HttpServletResponse response) {
        Captain captain = captainService.authenticate(request.getEmail(), request.getPassword());
        String accessToken  = jwtService.generateAccessToken(captain.getId(), AppRole.ROLE_CAPTAIN);
        String refreshToken = jwtService.generateRefreshToken(captain.getId(), captain.getTokenVersion());
        response.addCookie(refreshCookie(refreshToken));
        return new CaptainAuthResponse(accessToken, captain);
    }

    // Protected by SecurityConfig — hasRole("CAPTAIN") enforced before reaching here.
    @GetMapping("/profile")
    Map<String, Captain> profile() {
        return Map.of("captain", authService.getCurrentCaptain());
    }

    @PostMapping("/logout")
    Map<String, String> logout(HttpServletResponse response) {
        // Best-effort: increment tokenVersion to invalidate all refresh tokens.
        try {
            String captainId = authService.getCurrentSubjectId();
            if (captainId != null) {
                captainService.incrementTokenVersion(captainId);
            }
        } catch (Exception ignored) {
            // Clear the cookie regardless
        }
        Cookie expired = refreshCookie("");
        expired.setMaxAge(0);
        response.addCookie(expired);
        return Map.of("message", "Logout successfully");
    }

    @PostMapping("/refresh")
    CaptainAuthResponse refresh(
            @CookieValue(name = "refresh_token", required = false) String refreshToken,
            HttpServletResponse response) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new UnauthorizedException("Refresh token missing");
        }
        RefreshTokenClaims claims = jwtService.parseRefreshToken(refreshToken);
        Captain captain = captainService.findById(claims.subjectId())
                .orElseThrow(() -> new UnauthorizedException("Captain not found"));

        if (claims.tokenVersion() != captain.getTokenVersion()) {
            throw new UnauthorizedException("Refresh token has been invalidated");
        }

        String newAccessToken  = jwtService.generateAccessToken(captain.getId(), AppRole.ROLE_CAPTAIN);
        String newRefreshToken = jwtService.generateRefreshToken(captain.getId(), captain.getTokenVersion());
        response.addCookie(refreshCookie(newRefreshToken));
        return new CaptainAuthResponse(newAccessToken, captain);
    }

    private Cookie refreshCookie(String token) {
        Cookie cookie = new Cookie("refresh_token", token);
        cookie.setHttpOnly(true);
        cookie.setPath("/");
        return cookie;
    }
}
