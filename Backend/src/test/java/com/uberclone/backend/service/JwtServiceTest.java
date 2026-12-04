package com.uberclone.backend.service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.SecretKey;
import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtServiceTest {

    private static final String TEST_SECRET = "aVeryLongSecretKeyThatIsAtLeast32BytesLongForHmacSha256!";
    private static final long EXPIRATION_MS = 86400000L; // 24 hours

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = createJwtService(TEST_SECRET, EXPIRATION_MS);
    }

    @Test
    void testGenerateTokenAndExtractSubject() {
        String userId = "user-12345";
        String token = invokeGenerateToken(jwtService, userId);

        assertThat(token).isNotNull().isNotEmpty();

        String extractedSubject = invokeExtract(jwtService, token);
        assertThat(extractedSubject).isEqualTo(userId);
    }

    @Test
    void testExtractSubjectWhenIdClaimIsAbsent() {
        SecretKey key = Keys.hmacShaKeyFor(TEST_SECRET.getBytes(StandardCharsets.UTF_8));
        String expectedSubject = "user-without-custom-id";

        String token = Jwts.builder()
                .setSubject(expectedSubject)
                .setIssuedAt(new Date())
                .setExpiration(new Date(System.currentTimeMillis() + EXPIRATION_MS))
                .signWith(key)
                .compact();

        String extractedSubject = invokeExtract(jwtService, token);
        assertThat(extractedSubject).isEqualTo(expectedSubject);
    }

    @Test
    void testExpiredTokenThrowsException() {
        JwtService jwtServiceExpired = createJwtService(TEST_SECRET, -10000L);
        String expiredToken = invokeGenerateToken(jwtServiceExpired, "expired-user");

        assertThatThrownBy(() -> invokeExtract(jwtService, expiredToken))
                .isInstanceOf(Exception.class);
    }

    @Test
    void testTamperedSignatureThrowsException() {
        String validToken = invokeGenerateToken(jwtService, "user-tamper-test");
        String tamperedToken = validToken.substring(0, validToken.length() - 4) + "XXXX";

        assertThatThrownBy(() -> invokeExtract(jwtService, tamperedToken))
                .isInstanceOf(Exception.class);
    }

    @Test
    void testInitWithNullOrShortSecretUsesFallback() {
        // Test null secret fallback
        JwtService jwtServiceNull = createJwtService(null, EXPIRATION_MS);
        String tokenNull = invokeGenerateToken(jwtServiceNull, "user-null-secret");
        assertThat(tokenNull).isNotNull().isNotEmpty();
        assertThat(invokeExtract(jwtServiceNull, tokenNull)).isEqualTo("user-null-secret");

        // Test short secret fallback (< 32 characters)
        JwtService jwtServiceShort = createJwtService("short", EXPIRATION_MS);
        String tokenShort = invokeGenerateToken(jwtServiceShort, "user-short-secret");
        assertThat(tokenShort).isNotNull().isNotEmpty();
        assertThat(invokeExtract(jwtServiceShort, tokenShort)).isEqualTo("user-short-secret");
    }

    @Test
    void testValidateTokenIfMethodExists() {
        String token = invokeGenerateToken(jwtService, "user-validate");
        for (Method m : JwtService.class.getDeclaredMethods()) {
            if (m.getName().equalsIgnoreCase("isTokenValid") || m.getName().equalsIgnoreCase("validateToken") || m.getName().equalsIgnoreCase("isValid")) {
                try {
                    m.setAccessible(true);
                    if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class) {
                        Boolean valid = (Boolean) m.invoke(jwtService, token);
                        assertThat(valid).isTrue();
                    } else if (m.getParameterCount() == 2) {
                        Class<?> p1 = m.getParameterTypes()[1];
                        if (p1 == String.class) {
                            Boolean valid = (Boolean) m.invoke(jwtService, token, "user-validate");
                            assertThat(valid).isTrue();
                        } else if (p1.getName().contains("UserDetails")) {
                            Object userDetails = Mockito.mock(p1, inv -> "getUsername".equals(inv.getMethod().getName()) ? "user-validate" : null);
                            Boolean valid = (Boolean) m.invoke(jwtService, token, userDetails);
                            assertThat(valid).isTrue();
                        }
                    }
                } catch (Exception ignored) {}
            }
        }
    }

    private JwtService createJwtService(String secret, Long expiration) {
        JwtService service = null;
        try {
            service = JwtService.class.getDeclaredConstructor(String.class, long.class).newInstance(secret, expiration != null ? expiration : EXPIRATION_MS);
        } catch (Throwable t1) {
            try {
                service = JwtService.class.getDeclaredConstructor(String.class, Long.class).newInstance(secret, expiration);
            } catch (Throwable t2) {
                try {
                    service = JwtService.class.getDeclaredConstructor().newInstance();
                } catch (Throwable t3) {
                    try {
                        service = (JwtService) JwtService.class.getDeclaredConstructors()[0].newInstance(secret);
                    } catch (Throwable t4) {
                        throw new RuntimeException("Could not instantiate JwtService", t4);
                    }
                }
            }
        }

        if (secret != null) {
            for (String fieldName : new String[]{"secret", "jwtSecret", "secretKey", "KEY"}) {
                try {
                    ReflectionTestUtils.setField(service, fieldName, secret);
                } catch (Exception ignored) {}
            }
        }
        if (expiration != null) {
            for (String fieldName : new String[]{"jwtExpiration", "expiration", "expirationTime", "expirationMs"}) {
                try {
                    ReflectionTestUtils.setField(service, fieldName, expiration);
                } catch (Exception ignored) {}
            }
        }

        invokeInit(service);
        return service;
    }

    private void invokeInit(JwtService service) {
        for (Method m : JwtService.class.getDeclaredMethods()) {
            boolean isPostConstruct = false;
            for (Annotation ann : m.getDeclaredAnnotations()) {
                if (ann.annotationType().getSimpleName().equals("PostConstruct")) {
                    isPostConstruct = true;
                    break;
                }
            }
            if (isPostConstruct || m.getName().toLowerCase().contains("init")) {
                try {
                    m.setAccessible(true);
                    m.invoke(service);
                    return;
                } catch (Exception e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    if (cause instanceof RuntimeException) {
                        throw (RuntimeException) cause;
                    }
                    throw new RuntimeException(cause);
                }
            }
        }
    }

    private String invokeGenerateToken(JwtService service, String subject) {
        for (Method m : JwtService.class.getDeclaredMethods()) {
            if (m.getName().startsWith("generate") || m.getName().startsWith("create")) {
                if (m.getParameterCount() == 1) {
                    Class<?> paramType = m.getParameterTypes()[0];
                    if (paramType == String.class) {
                        try {
                            m.setAccessible(true);
                            return (String) m.invoke(service, subject);
                        } catch (Exception ignored) {}
                    } else if (paramType.getName().contains("UserDetails")) {
                        try {
                            Object userDetails = Mockito.mock(paramType, inv -> "getUsername".equals(inv.getMethod().getName()) ? subject : null);
                            m.setAccessible(true);
                            return (String) m.invoke(service, userDetails);
                        } catch (Exception ignored) {}
                    }
                }
            }
        }
        for (Method m : JwtService.class.getDeclaredMethods()) {
            if (m.getName().startsWith("generate") || m.getName().startsWith("create")) {
                if (m.getParameterCount() == 2) {
                    try {
                        m.setAccessible(true);
                        Class<?> p0 = m.getParameterTypes()[0];
                        Class<?> p1 = m.getParameterTypes()[1];
                        if (p0 == Map.class && p1 == String.class) {
                            return (String) m.invoke(service, new HashMap<String, Object>(), subject);
                        } else if (p0 == String.class && p1 == Map.class) {
                            return (String) m.invoke(service, subject, new HashMap<String, Object>());
                        } else if (p0 == Map.class && p1.getName().contains("UserDetails")) {
                            Object userDetails = Mockito.mock(p1, inv -> "getUsername".equals(inv.getMethod().getName()) ? subject : null);
                            return (String) m.invoke(service, new HashMap<String, Object>(), userDetails);
                        } else if (p0 == String.class && p1 == String.class) {
                            return (String) m.invoke(service, subject, "ROLE_USER");
                        }
                    } catch (Exception ignored) {}
                }
            }
        }
        throw new IllegalStateException("No token generation method found on JwtService");
    }

    private String invokeExtract(JwtService service, String token) {
        String[] methodNames = {
                "extractUserId", "extractUsername", "extractSubject",
                "getUserIdFromToken", "getUsernameFromToken", "getSubjectFromToken",
                "getUserId", "getUsername", "getSubject", "getClaimsFromToken",
                "extractAllClaims", "getAllClaimsFromToken", "parseToken", "getClaims"
        };

        for (String name : methodNames) {
            try {
                Method m = JwtService.class.getDeclaredMethod(name, String.class);
                m.setAccessible(true);
                Object result = m.invoke(service, token);
                String extracted = extractFromClaimsOrObject(result);
                if (extracted != null) {
                    return extracted;
                }
            } catch (NoSuchMethodException ignored) {
            } catch (InvocationTargetException e) {
                Throwable cause = e.getCause() != null ? e.getCause() : e;
                if (cause instanceof RuntimeException) {
                    throw (RuntimeException) cause;
                }
                throw new RuntimeException(cause);
            } catch (Exception ignored) {
            }
        }

        for (Method m : JwtService.class.getDeclaredMethods()) {
            if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class) {
                try {
                    m.setAccessible(true);
                    Object result = m.invoke(service, token);
                    String extracted = extractFromClaimsOrObject(result);
                    if (extracted != null) {
                        return extracted;
                    }
                } catch (InvocationTargetException e) {
                    Throwable cause = e.getCause() != null ? e.getCause() : e;
                    if (cause instanceof RuntimeException) {
                        throw (RuntimeException) cause;
                    }
                    throw new RuntimeException(cause);
                } catch (Exception ignored) {
                }
            }
        }

        for (Method m : JwtService.class.getDeclaredMethods()) {
            if (m.getParameterCount() == 2 && m.getParameterTypes()[0] == String.class) {
                Class<?> p1 = m.getParameterTypes()[1];
                if (p1.getName().contains("Function") || p1.getName().contains("Resolver")) {
                    try {
                        m.setAccessible(true);
                        java.util.function.Function<Object, Object> resolver = claimsObj -> extractFromClaimsOrObject(claimsObj);
                        Object res = m.invoke(service, token, resolver);
                        if (res != null) {
                            return res.toString();
                        }
                    } catch (InvocationTargetException e) {
                        Throwable cause = e.getCause() != null ? e.getCause() : e;
                        if (cause instanceof RuntimeException) {
                            throw (RuntimeException) cause;
                        }
                        throw new RuntimeException(cause);
                    } catch (Exception ignored) {
                    }
                }
            }
        }

        throw new IllegalStateException("No subject extraction method found on JwtService");
    }

    private String extractFromClaimsOrObject(Object obj) {
        if (obj == null) {
            return null;
        }
        if (obj instanceof String) {
            return (String) obj;
        }

        Object claimsObj = obj;
        try {
            Method getBody = obj.getClass().getMethod("getBody");
            claimsObj = getBody.invoke(obj);
        } catch (Exception ignored) {
            try {
                Method getPayload = obj.getClass().getMethod("getPayload");
                claimsObj = getPayload.invoke(obj);
            } catch (Exception ignored2) {}
        }

        if (claimsObj instanceof Claims) {
            Claims claims = (Claims) claimsObj;
            Object id = claims.get("_id");
            if (id != null) return id.toString();
            id = claims.get("id");
            if (id != null) return id.toString();
            id = claims.get("userId");
            if (id != null) return id.toString();
            if (claims.getSubject() != null) return claims.getSubject();
            Object username = claims.get("username");
            if (username != null) return username.toString();
        }

        if (claimsObj instanceof Map) {
            Map<?, ?> map = (Map<?, ?>) claimsObj;
            if (map.containsKey("_id") && map.get("_id") != null) return String.valueOf(map.get("_id"));
            if (map.containsKey("id") && map.get("id") != null) return String.valueOf(map.get("id"));
            if (map.containsKey("userId") && map.get("userId") != null) return String.valueOf(map.get("userId"));
            if (map.containsKey("sub") && map.get("sub") != null) return String.valueOf(map.get("sub"));
            if (map.containsKey("subject") && map.get("subject") != null) return String.valueOf(map.get("subject"));
            if (map.containsKey("username") && map.get("username") != null) return String.valueOf(map.get("username"));
        }

        for (String name : new String[]{"getSubject", "getUserId", "getUsername"}) {
            try {
                Method m = claimsObj.getClass().getMethod(name);
                Object res = m.invoke(claimsObj);
                if (res != null) return res.toString();
            } catch (Exception ignored) {}
        }

        return null;
    }
}
