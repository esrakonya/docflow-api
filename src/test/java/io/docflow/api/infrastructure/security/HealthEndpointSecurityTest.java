package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Docker, Kubernetes, yük dengeleyici gibi sistemler uygulamaya "ayakta mısın?" diye
// /actuator/health üzerinden sorar. Bu sistemlerin elinde admin şifresi yoktur,
// o yüzden health'in kimlik istemeden cevap vermesi gerekir.
class HealthEndpointSecurityTest extends BaseIntegrationTest {

    @Test
    void healthEndpoint_isReachableWithoutLogin() throws Exception {

        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }
}
