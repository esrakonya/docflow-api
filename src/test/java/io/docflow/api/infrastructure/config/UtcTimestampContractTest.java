package io.docflow.api.infrastructure.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Pins the README promise that every time the API sends is in UTC ("Z"), whatever time zone
 * the server runs in. CI already runs in UTC, so the tests use a +03:00 value on purpose:
 * a check that only looked at "now" would pass on CI without the rule.
 */
class UtcTimestampContractTest extends BaseIntegrationTest {

    private static final OffsetDateTime ISTANBUL_TIME = OffsetDateTime.of(2026, 12, 21, 12, 0, 0, 0, ZoneOffset.ofHours(3));

    @Autowired private ObjectMapper objectMapper;

    record Sample(OffsetDateTime at) { }

    @Test
    void jsonWritesOffsetTimesInUtc() throws Exception {
        String json = objectMapper.writeValueAsString(new Sample(ISTANBUL_TIME));

        assertThat(json).isEqualTo("{\"at\":\"2026-12-21T09:00:00Z\"}");
    }

    @Test
    void keyExpiryHeaderIsInUtc() throws Exception {
        String apiKey = "utc-test-" + UUID.randomUUID();
        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("UTC Co")
                .status(ClientStatus.ACTIVE)
                .planName("FREE")
                .monthlyQuota(100)
                .rateLimitPerMin(5)
                .expiresAt(OffsetDateTime.now(ZoneOffset.ofHours(3)).plusDays(3))
                .build()));

        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", apiKey))
                .andExpect(header().string("X-API-Key-Expires-At", endsWith("Z")));
    }

    @Test
    void keyCreatedThroughTheApiReportsUtc() throws Exception {
        String registration = mockMvc.perform(post("/api/v1/admin/clients")
                        .header("Authorization", "Bearer " + seededAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"UTC Key Co\"}"))
                .andReturn().getResponse().getContentAsString();
        String clientId = objectMapper.readTree(registration).get("clientId").asText();

        mockMvc.perform(post("/api/v1/admin/clients/" + clientId + "/keys")
                        .header("Authorization", "Bearer " + seededAdminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"label\":\"utc\"}"))
                .andExpect(status().is2xxSuccessful())
                .andExpect(jsonPath("$.createdAt", endsWith("Z")));
    }
}
