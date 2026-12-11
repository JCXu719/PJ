package com.campus.d.rbac.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String SECRET = "campus-test-secret-for-jwt-0123456789";

    private JwtService service(String secret, long expiresInSeconds) {
        JwtProperties properties = new JwtProperties();
        properties.setSecret(secret);
        properties.setExpiresInSeconds(expiresInSeconds);
        return new JwtService(properties);
    }

    @Test
    void issuesTokenThatCanBeParsed() {
        JwtService jwtService = service(SECRET, 7200);

        JwtService.IssuedToken issued = jwtService.issue(101L, "student01");
        JwtService.ParsedToken parsed = jwtService.parse(issued.token());

        assertEquals(101L, parsed.userId());
        assertEquals("student01", parsed.username());
        assertTrue(parsed.expiresAt().isAfter(java.time.Instant.now()));
        assertEquals(7200, issued.expiresInSeconds());
    }

    @Test
    void rejectsExpiredToken() {
        JwtService jwtService = service(SECRET, -60);
        String token = jwtService.issue(101L, "student01").token();

        assertThrows(JwtException.class, () -> jwtService.parse(token));
    }

    @Test
    void rejectsTokenSignedWithAnotherSecret() {
        String token = service(SECRET, 7200).issue(101L, "student01").token();
        JwtService other = service("another-test-secret-0123456789-abcdef", 7200);

        assertThrows(JwtException.class, () -> other.parse(token));
    }

    @Test
    void rejectsSecretShorterThan32Bytes() {
        assertThrows(IllegalStateException.class, () -> service("short-secret", 7200));
    }
}
