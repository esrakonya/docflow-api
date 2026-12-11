package io.docflow.api.web.auth;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Five failed logins from the same IP for the same username lock that pair for a while,
// even for the correct password. Other IPs are not affected, so an attacker cannot lock
// the real admin out.
class AdminLoginAttemptLimitTest extends BaseIntegrationTest {

    @Value("${app.admin.username}")
    private String adminUsername;

    @Value("${app.admin.password}")
    private String adminPassword;

    @Test
    void correctPasswordIsRejectedAfterFiveFailures() throws Exception {
        String ip = "203.0.113.21";

        for (int i = 0; i < 5; i++) {
            login(ip, adminUsername, "wrong-password")
                    .andExpect(status().isUnauthorized());
        }

        login(ip, adminUsername, adminPassword)
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"));
    }

    @Test
    void lockDoesNotAffectOtherIps() throws Exception {
        String attackerIp = "203.0.113.22";
        String adminIp = "203.0.113.23";

        for (int i = 0; i < 5; i++) {
            login(attackerIp, adminUsername, "wrong-password")
                    .andExpect(status().isUnauthorized());
        }
        login(adminIp, adminUsername, adminPassword)
                .andExpect(status().isOk());
    }

    @Test
    void successfulLoginResetsFailureCount() throws Exception {
        String ip = "203.0.113.24";
        for (int i = 0; i < 4; i++) {
            login(ip, adminUsername, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(ip, adminUsername, adminPassword).andExpect(status().isOk());

        for (int i = 0; i < 4; i++) {
            login(ip, adminUsername, "wrong-password").andExpect(status().isUnauthorized());
        }
        login(ip, adminUsername, adminPassword).andExpect(status().isOk());
    }

    private ResultActions login(String ip, String username, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login")
                .with(request -> {
                    request.setRemoteAddr(ip);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}"));
    }
}
