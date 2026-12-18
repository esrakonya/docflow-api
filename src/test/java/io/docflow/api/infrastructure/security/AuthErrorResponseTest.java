package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthErrorResponseTest extends BaseIntegrationTest {

    @Test
    void missingApiKeyReturns401WithStandardBody() throws Exception {
        mockMvc.perform(get("/api/v1/documents"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("AUTHENTICATION_REQUIRED")))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    void missingTokenOnAdminApiReturns401WithStandardBody() throws Exception {
        mockMvc.perform(post("/api/v1/admin/clients"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("AUTHENTICATION_REQUIRED")));
    }

    @Test
    void malformedTokenReturnsStandardBody() throws Exception {
        mockMvc.perform(post("/api/v1/admin/clients")
                .header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("INVALID_TOKEN")))
                .andExpect(jsonPath("$.message", is("Invalid token format")));

    }
}
