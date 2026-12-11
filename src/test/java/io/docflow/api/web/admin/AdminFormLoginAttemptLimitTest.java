package io.docflow.api.web.admin;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminFormLoginAttemptLimitTest extends BaseIntegrationTest {

    @Value("${app.admin.username}") private String adminUsername;
    @Value("${app.admin.password}") private String adminPassword;

    @Test
    void correctPasswordIsRejectedAfterFiveFailures() throws Exception {
        String ip = "203.0.113.31";
        for (int i = 0; i < 5; i++) {
            login(ip, adminUsername, "wrong-password").andExpect(redirectedUrl("/admin/login?error"));
        }
        login(ip, adminUsername, adminPassword).andExpect(redirectedUrl("/admin/login?locked"));
    }

    @Test
    void lockDoesNotAffectOtherIps() throws Exception {
        String attackerIp = "203.0.113.32";
        String adminIp = "203.0.113.33";
        for (int i = 0; i < 5; i++) {
            login(attackerIp, adminUsername, "wrong-password").andExpect(redirectedUrl("/admin/login?error"));
        }
        login(adminIp, adminUsername, adminPassword).andExpect(redirectedUrl("/admin/dashboard"));
    }

    @Test
    void loginPageShowsLockedMessage() throws Exception {
        mockMvc.perform(get("/admin/login").param("locked", ""))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Too many failed attempts")));
    }

    @Test
    void successfulLoginResetsFailureCount() throws Exception {
        String ip = "203.0.113.34";
        for (int i = 0; i < 4; i++) {
            login(ip, adminUsername, "wrong-password").andExpect(redirectedUrl("/admin/login?error"));
        }
        login(ip, adminUsername, adminPassword).andExpect(redirectedUrl("/admin/dashboard"));

        for (int i = 0; i < 4; i++) {
            login(ip, adminUsername, "wrong-password").andExpect(redirectedUrl("/admin/login?error"));
        }
        login(ip, adminUsername, adminPassword).andExpect(redirectedUrl("/admin/dashboard"));
    }

    private ResultActions login(String ip, String username, String password) throws Exception {
        return mockMvc.perform(post("/admin/login")
                .param("username", username)
                .param("password", password)
                .with(csrf())
                .with(request -> { request.setRemoteAddr(ip); return request; }));
    }
}
