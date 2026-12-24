package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.docflow.api.infrastructure.config.JwtProperties;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import java.time.OffsetDateTime;
import java.util.Date;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// An admin JWT is checked against the admin's database record on every request,
// so a token stops working when the password changes or the admin is removed.
class AdminTokenRevocationTest extends BaseIntegrationTest {

    // Authenticated requests to this endpoint get 404 for an unknown document;
    // that tells "let in" apart from "rejected by the JWT filter" (401).
    private static final String CORRECTION_JSON = """
            {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
             "totalAmount":118.00,"taxAmount":18.00,"currency":"TRY"}
            """;

    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private JwtService jwtService;
    @Autowired private JwtProperties jwtProperties;

    @Test
    void currentTokenIsAccepted() throws Exception {
        AdminUser admin = saveAdmin("ROLE_ADMIN");

        callAdminEndpoint(jwtService.generateToken(admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void tokenIssuedBeforePasswordChangeIsRejected() throws Exception {
        AdminUser admin = saveAdmin("ROLE_ADMIN");
        String token = jwtService.generateToken(admin);

        admin.changePassword("new-hash");
        adminUserRepository.save(admin);

        callAdminEndpoint(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    @Test
    void tokenIssuedAfterPasswordChangeIsAccepted() throws Exception {
        AdminUser admin = saveAdmin("ROLE_ADMIN");
        admin.changePassword("new-hash");
        admin = adminUserRepository.save(admin);

        callAdminEndpoint(jwtService.generateToken(admin))
                .andExpect(status().isNotFound());
    }

    @Test
    void tokenOfRemovedAdminIsRejected() throws Exception {
        AdminUser admin = saveAdmin("ROLE_ADMIN");
        String token = jwtService.generateToken(admin);

        adminUserRepository.delete(admin);

        callAdminEndpoint(token)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    // Tokens issued by earlier versions have no version claim and cannot be revoked.
    @Test
    void tokenWithoutVersionIsRejected() throws Exception {
        AdminUser admin = saveAdmin("ROLE_ADMIN");
        String legacyToken = Jwts.builder()
                .subject(admin.getUserName())
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(jwtProperties.getSecret())))
                .compact();

        callAdminEndpoint(legacyToken)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }

    // The role comes from the database record, not from the filter.
    @Test
    void userWithoutAdminRoleIsForbidden() throws Exception {
        AdminUser support = saveAdmin("ROLE_SUPPORT");

        callAdminEndpoint(jwtService.generateToken(support))
                .andExpect(status().isForbidden());
    }

    private AdminUser saveAdmin(String role) {
        return adminUserRepository.save(AdminUser.builder()
                .userName("admin-" + UUID.randomUUID().toString().substring(0, 8))
                .password("hash")
                .role(role)
                .createdAt(OffsetDateTime.now())
                .build());
    }

    private ResultActions callAdminEndpoint(String token) throws Exception {
        return mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(CORRECTION_JSON));
    }
}
