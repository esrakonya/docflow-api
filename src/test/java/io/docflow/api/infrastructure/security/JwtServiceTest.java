package io.docflow.api.infrastructure.security;

import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.infrastructure.config.JwtProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.security.SignatureException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for JWT (JSON Web Token) operations.
 * Validates token generation, cryptographic signature verification,
 * subject extraction, and expiration logic for Admin authentication.
 */
public class JwtServiceTest {
    private JwtService jwtService;
    private JwtProperties properties;

    @BeforeEach
    void setUp() {
        properties = new JwtProperties();
        properties.setSecret("dGVzdC1zZWNyZXQta2V5LWF0LWxlYXN0LTMyLWJ5dGVz");
        properties.setExpirationMs(3600000);
        jwtService = new JwtService(properties);
    }

    @Test
    @DisplayName("Token carries the admin's username and token version")
    void tokenCarriesUsernameAndVersion() {
        AdminUser admin = AdminUser.builder().userName("admin").tokenVersion(7).build();

        Claims claims = jwtService.parseToken(jwtService.generateToken(admin));

        assertEquals("admin", claims.getSubject());
        assertEquals(7, JwtService.tokenVersionOf(claims));
    }

    @Test
    @DisplayName("A token signed with another secret is rejected")
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtProperties other = new JwtProperties();
        other.setSecret("YW5vdGhlci1zZWNyZXQta2V5LWF0LWxlYXN0LTMyLWJ5dGVz");
        other.setExpirationMs(3600000);
        String foreignToken = new JwtService(other).generateToken(AdminUser.builder().userName("admin").build());

        assertThrows(SignatureException.class, () -> jwtService.parseToken(foreignToken));
    }

    @Test
    @DisplayName("A JWT secret that cannot sign tokens stops startup instead of failing the first login")
    void unusableSecretFailsAtStartup() {
        properties.setSecret("change_this_to_a_long_random_base64_secret_at_least_32_bytes");

        assertThrows(IllegalStateException.class, () -> new JwtService(properties).checkSecret());
    }
}
