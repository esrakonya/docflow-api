package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.is;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class ApiKeyErrorResponseTest extends BaseIntegrationTest {

    @Test
    void unknownApiKeyReturnsStandardErrorBody() throws Exception {
        mockMvc.perform(get("/api/v1/documents")
                .header("X-API-KEY", "no-such-key" + UUID.randomUUID()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("INVALID_API_KEY")))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void suspendedClientReturnsStandardErrorBody() throws Exception {
        String apiKey = "suspended-" + UUID.randomUUID();
        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Suspended Co")
                .status(ClientStatus.SUSPENDED)
                .build()));

        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", apiKey))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code", is("CLIENT_NOT_ACTIVE")))
                .andExpect(jsonPath("$.message", is("API Key is SUSPENDED")))
                .andExpect(jsonPath("$.timestamp").isNotEmpty());
    }

    @Test
    void unexpectedLookupFailureReturnsStandardErrorBody() throws Exception {
        String apiKey = "boom-" + UUID.randomUUID();
        when(clientCacheService.getClientByApiKey(apiKey)).thenThrow(new RuntimeException("Redis down"));

        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", apiKey))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code", is("INTERNAL_SERVER_ERROR")))
                .andExpect(jsonPath("$.message", is("Internal authentication error")));
    }
}
