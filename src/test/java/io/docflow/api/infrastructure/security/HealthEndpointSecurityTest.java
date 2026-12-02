package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Docker, Kubernetes and load balancers ask the app "are you up?" via /actuator/health.
// They have no admin credentials, so health must answer without authentication.
class HealthEndpointSecurityTest extends BaseIntegrationTest {

    @Test
    void healthEndpoint_isReachableWithoutLogin() throws Exception {

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }
}
