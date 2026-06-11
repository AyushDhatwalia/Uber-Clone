package com.uberclone.backend.service;

import com.uberclone.backend.dto.AccessTokenClaims;
import com.uberclone.backend.dto.RefreshTokenClaims;
import com.uberclone.backend.exception.UnauthorizedException;
import com.uberclone.backend.security.AppRole;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;

import jakarta.annotation.PostConstruct;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.Assert;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private static final String CLAIM_TYPE    = "type";
    private static final String TYPE_ACCESS   = "access";
    private static final String TYPE_REFRESH  = "refresh";
    private static final String CLAIM_VERSION = "ver";
    private static final String CLAIM_ROLE    = "role";

    private final SecretKey signingKey;
    private final long      accessExpirationMinutes;
    private final long      refreshExpirationDays;
    private final String    issuer;

    public JwtService(
            @Value("${app.jwt.secret}")String secret,
            @Value("${app.jwt.access-expiration-minutes}") long accessExpirationMinutes,
            @Value("${app.jwt.refresh-expiration-days}") long refreshExpirationDays,
            @Value("${app.jwt.issuer}") String issuer) {

        this.signingKey              = buildSigningKey(secret);
        this.accessExpirationMinutes = accessExpirationMinutes;
        this.refreshExpirationDays   = refreshExpirationDays;
        this.issuer                  = issuer;
    }

    @PostConstruct
    void validateConfiguration() {
        Assert.isTrue(accessExpirationMinutes > 0, "app.jwt.access-expiration-minutes must be a positive integer");
        Assert.isTrue(refreshExpirationDays > 0,
                "app.jwt.refresh-expiration-days must be a positive integer");
        Assert.hasText(issuer,
                "app.jwt.issuer must not be blank");
        log.info("JwtService initialised – issuer='{}', accessTTL={}min, refreshTTL={}d",
                issuer, accessExpirationMinutes, refreshExpirationDays);
    }

    public String generateAccessToken(String subjectId, AppRole role) {
        Assert.hasText(subjectId, "subjectId must not be blank");
        Assert.notNull(role, "role must not be null");
        Instant now = Instant.now();
        String token = Jwts.builder()
                .issuer(issuer)
                .subject(subjectId)
                .claim(CLAIM_TYPE, TYPE_ACCESS)
                .claim(CLAIM_ROLE, role.authority())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessExpirationMinutes, ChronoUnit.MINUTES)))
                .signWith(signingKey)
                .compact();
        log.debug("Access token generated for subject='{}' role='{}'", subjectId, role);
        return token;
    }

    public String generateRefreshToken(String subjectId, int tokenVersion) {
        Assert.hasText(subjectId, "subjectId must not be blank");
        Instant now = Instant.now();
        String token = Jwts.builder()
                .id(UUID.randomUUID().toString())           // jti – unique token ID
                .issuer(issuer)
                .subject(subjectId)
                .claim(CLAIM_TYPE, TYPE_REFRESH)
                .claim(CLAIM_VERSION, tokenVersion)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(refreshExpirationDays, ChronoUnit.DAYS)))
                .signWith(signingKey)
                .compact();
        log.debug("Refresh token generated for subject='{}' version={}", subjectId, tokenVersion);
        return token;
    }

    /**
     * Validates and parses an access token.
     *
     * @return {@link AccessTokenClaims} containing the subject ID and the {@link AppRole}
     * @throws com.uberclone.backend.exception.UnauthorizedException on any validation failure
     */
    public AccessTokenClaims parseAccessToken(String token) {
        Claims claims = parseClaims(token, TYPE_ACCESS);
        String subjectId = claims.getSubject();
        String roleStr = claims.get(CLAIM_ROLE, String.class);
        AppRole role;
        try {
            role = AppRole.valueOf(roleStr);
        } catch (IllegalArgumentException | NullPointerException ex) {
            log.warn("Access token contains unknown role claim: '{}'", roleStr);
            throw new UnauthorizedException("Invalid token role");
        }
        return new AccessTokenClaims(subjectId, role);
    }

    public RefreshTokenClaims parseRefreshToken(String token) {
        Claims claims = parseClaims(token, TYPE_REFRESH);
        String subjectId = claims.getSubject();
        int version = ((Number) claims.get(CLAIM_VERSION)).intValue();
        return new RefreshTokenClaims(subjectId, version);
    }
    private Claims parseClaims(String token, String expectedType) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Token must not be null or blank");
        }
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(issuer)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            if (!expectedType.equals(claims.get(CLAIM_TYPE))) {
                log.warn("Token type mismatch – expected='{}' actual='{}'",
                        expectedType, claims.get(CLAIM_TYPE));
                throw new UnauthorizedException("Invalid token type");
            }
            return claims;

        } catch (ExpiredJwtException ex) {
            log.debug("Rejected expired {} token", expectedType);
            throw new UnauthorizedException("Token has expired");
        } catch (JwtException ex) {
            log.warn("JWT validation failed for {} token: {}", expectedType, ex.getMessage());
            throw new UnauthorizedException("Invalid token");
        }
    }

    private static SecretKey buildSigningKey(String secret) {
        Assert.hasText(secret, "app.jwt.secret must not be blank");

        if ("change-this-secret-before-production".equals(secret)) {
            throw new IllegalArgumentException(
                    "app.jwt.secret is set to the default placeholder value. " +
                    "Generate a cryptographically random secret of at least 32 bytes " +
                    "and set the JWT_SECRET environment variable before starting the application.");
        }

        byte[] keyBytes = secret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalArgumentException(
                    "app.jwt.secret must be at least 32 bytes (256 bits) when encoded as UTF-8. " +
                    "Current length: " + keyBytes.length + " bytes.");
        }

        return Keys.hmacShaKeyFor(keyBytes);
    }
}
