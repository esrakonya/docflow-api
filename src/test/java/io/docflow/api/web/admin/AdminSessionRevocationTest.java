package io.docflow.api.web.admin;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.admin.entity.AdminUser;
import io.docflow.api.core.admin.repository.AdminUserRepository;
import io.docflow.api.infrastructure.security.PanelSessions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Admin panel sessions live in Redis, so a restart does not end them. They are checked
// against the admin's token version on every request, like admin JWTs.
class AdminSessionRevocationTest extends BaseIntegrationTest {

    private static final String PASSWORD = "session-test-password";

    @Autowired private AdminUserRepository adminUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void sessionFromRealLoginKeepsWorking() throws Exception {
        AdminUser admin = saveAdmin();
        MockHttpSession session = logIn(admin);

        mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void sessionEndsWhenThePasswordChanges() throws Exception {
        AdminUser admin = saveAdmin();
        MockHttpSession session = logIn(admin);

        admin.changePassword(passwordEncoder.encode("a-new-password"));
        adminUserRepository.save(admin);

        mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(redirectedUrl("/admin/login?revoked"));
        assertThat(session.getAttribute(PanelSessions.ADMIN.loginAttribute()))
                .as("the admin login is removed from the session, not just redirected").isNull();
    }

    @Test
    void sessionEndsWhenTheAdminIsRemoved() throws Exception {
        AdminUser admin = saveAdmin();
        MockHttpSession session = logIn(admin);

        adminUserRepository.delete(admin);

        mockMvc.perform(get("/admin/dashboard").session(session))
                .andExpect(redirectedUrl("/admin/login?revoked"));
    }

    // Sessions created before this change hold a principal without a token version.
    @Test
    void sessionWithoutTokenVersionEnds() throws Exception {
        AdminUser admin = saveAdmin();

        mockMvc.perform(get("/admin/dashboard").with(user(admin.getUserName()).roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/login?revoked"));
    }

    @Test
    void loginPageExplainsWhyTheSessionEnded() throws Exception {
        mockMvc.perform(get("/admin/login").param("revoked", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("admin password was changed")));
    }

    private AdminUser saveAdmin() {
        return adminUserRepository.save(AdminUser.builder()
                .userName("session-admin-" + UUID.randomUUID().toString().substring(0, 8))
                .password(passwordEncoder.encode(PASSWORD))
                .role("ROLE_ADMIN")
                .createdAt(OffsetDateTime.now())
                .build());
    }

    private MockHttpSession logIn(AdminUser admin) throws Exception {
        return (MockHttpSession) mockMvc.perform(formLogin("/admin/login").user(admin.getUserName()).password(PASSWORD))
                .andExpect(redirectedUrl("/admin/dashboard"))
                .andReturn().getRequest().getSession(false);
    }
}
