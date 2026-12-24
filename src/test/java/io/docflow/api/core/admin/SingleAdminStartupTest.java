package io.docflow.api.core.admin;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.docflow.api.infrastructure.security.AdminUserInitializer;
import io.docflow.api.infrastructure.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// After ADMIN_USERNAME changes, the account it used to name must stop working at the
// next startup, including the tokens issued to it.
class SingleAdminStartupTest extends BaseIntegrationTest {

    @Autowired private AdminUserInitializer adminUserInitializer;
    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private JwtService jwtService;
    @Value("${app.admin.username}") private String configuredAdmin;

    @Test
    void startupRemovesTheAdminFromAnEarlierUsernameAndItsTokensStopWorking() throws Exception {
        AdminUser previous = adminUserRepository.save(AdminUser.builder()
                .userName("previous-admin-" + UUID.randomUUID().toString().substring(0, 8))
                .password("hash")
                .role("ROLE_ADMIN")
                .createdAt(OffsetDateTime.now())
                .build());
        String previousToken = jwtService.generateToken(previous);

        adminUserInitializer.run();

        assertThat(adminUserRepository.findByUserName(previous.getUserName())).isEmpty();
        assertThat(adminUserRepository.findByUserName(configuredAdmin)).isPresent();

        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + previousToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
    }
}
