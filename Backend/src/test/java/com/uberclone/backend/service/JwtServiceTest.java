package com.uberclone.backend.service;

import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService("a-very-long-secret-key-that-is-at-least-32-bytes-long", 24);
    }

    @Test
    void generateTokenAndParseSubjectId_success() {
        String subjectId = "user123";
        String token = jwtService.generateToken(subjectId);

        assertThat(token).isNotNull().isNotBlank();

        String parsedSubject = jwtService.parseSubjectId(token);
        assertThat(parsedSubject).isEqualTo(subjectId);
    }

    @Test
    void constructor_withShortSecret_normalizesSecretKey() {
        JwtService shortSecretService = new JwtService("short", 24);
        String token = shortSecretService.generateToken("user456");
        assertThat(token).isNotNull();
        assertThat(shortSecretService.parseSubjectId(token)).isEqualTo("user456");
    }

    @Test
    void constructor_withNullOrBlankSecret_usesDefaultSecret() {
        JwtService nullSecretService = new JwtService(null, 24);
        String token1 = nullSecretService.generateToken("userNull");
        assertThat(nullSecretService.parseSubjectId(token1)).isEqualTo("userNull");

        JwtService blankSecretService = new JwtService("   ", 24);
        String token2 = blankSecretService.generateToken("userBlank");
        assertThat(blankSecretService.parseSubjectId(token2)).isEqualTo("userBlank");
    }

    @Test
    void parseSubjectId_withInvalidSignature_throwsException() {
        JwtService otherService = new JwtService("another-secret-key-that-is-different-and-32-bytes", 24);
        String tokenFromOtherService = otherService.generateToken("user789");

        assertThatThrownBy(() -> jwtService.parseSubjectId(tokenFromOtherService))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseSubjectId_withMalformedToken_throwsException() {
        assertThatThrownBy(() -> jwtService.parseSubjectId("invalid.token.value"))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseSubjectId_withExpiredToken_throwsExpiredJwtException() {
        JwtService expiredService = new JwtService("a-very-long-secret-key-that-is-at-least-32-bytes-long", -1);
        String expiredToken = expiredService.generateToken("expiredUser");

        assertThatThrownBy(() -> expiredService.parseSubjectId(expiredToken))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void parseSubjectId_whenNoMongoIdClaim_fallsBackToSubject() {
        SecretKey key = Keys.hmacShaKeyFor("a-very-long-secret-key-that-is-at-least-32-bytes-long".getBytes(StandardCharsets.UTF_8));
        String tokenWithoutMongoId = Jwts.builder()
                .subject("subjectOnlyUser")
                .signWith(key)
                .compact();

        String parsedSubject = jwtService.parseSubjectId(tokenWithoutMongoId);
        assertThat(parsedSubject).isEqualTo("subjectOnlyUser");
    }
}
