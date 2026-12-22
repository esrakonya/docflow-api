package io.docflow.api.web.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * POST /dashboard/login answers a failed JSON login the way the API answers a bad API key:
 * 401 with the standard error body and the same codes. It used to send an empty 401.
 * The HTML form keeps its single message for every failure.
 */
class DashboardLoginTest extends BaseIntegrationTest {

    @Autowired private TestRestTemplate rest;
    @Autowired private ObjectMapper objectMapper;

    @Test
    void unknownKeyGetsTheStandardErrorBody() throws Exception {
        when(clientCacheService.getClientByApiKey("no-such-key")).thenReturn(Optional.empty());

        jsonLogin("no-such-key")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_API_KEY"))
                .andExpect(jsonPath("$.message").value("Invalid API Key"))
                .andExpect(jsonPath("$.timestamp", endsWith("Z")))
                .andExpect(jsonPath("$.details").isEmpty());
    }

    @Test
    void keyOfAnInactiveClientSaysSo() throws Exception {
        when(clientCacheService.getClientByApiKey("suspended-key")).thenReturn(Optional.of(client(ClientStatus.SUSPENDED)));

        jsonLogin("suspended-key")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("CLIENT_NOT_ACTIVE"))
                .andExpect(jsonPath("$.message").value("API Key is SUSPENDED"));
    }

    @Test
    void validKeyStillLogsIn() throws Exception {
        when(clientCacheService.getClientByApiKey("good-key")).thenReturn(Optional.of(client(ClientStatus.ACTIVE)));

        jsonLogin("good-key")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Login successful"));
    }

    @Test
    void formLoginKeepsOneMessageForEveryFailure() throws Exception {
        when(clientCacheService.getClientByApiKey("no-such-key")).thenReturn(Optional.empty());
        when(clientCacheService.getClientByApiKey("suspended-key")).thenReturn(Optional.of(client(ClientStatus.SUSPENDED)));

        for (String key : new String[]{"no-such-key", "suspended-key"}) {
            mockMvc.perform(post("/dashboard/login").with(csrf())
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                            .param("apiKey", key))
                    .andExpect(status().isOk())
                    .andExpect(content().string(containsString("Invalid or inactive API key.")));
        }
    }

    @Test
    void formLoginWithAValidKeyOpensTheDashboard() throws Exception {
        when(clientCacheService.getClientByApiKey("good-key")).thenReturn(Optional.of(client(ClientStatus.ACTIVE)));

        mockMvc.perform(post("/dashboard/login").with(csrf())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("apiKey", "good-key"))
                .andExpect(redirectedUrl("/dashboard"));
    }

    /** The README's script flow, on the real server: read the CSRF token, keep the cookie, post JSON. */
    @Test
    void scriptFlowFromTheReadmeWorksOnTheRealServer() throws Exception {
        when(clientCacheService.getClientByApiKey("no-such-key")).thenReturn(Optional.empty());
        when(clientCacheService.getClientByApiKey("good-key")).thenReturn(Optional.of(client(ClientStatus.ACTIVE)));

        assertThat(realJsonLogin("no-such-key").getStatusCode().value()).isEqualTo(401);
        assertThat(objectMapper.readTree(realJsonLogin("no-such-key").getBody()).get("code").asText())
                .isEqualTo("INVALID_API_KEY");
        assertThat(realJsonLogin("good-key").getStatusCode().value()).isEqualTo(200);
    }

    private ResultActions jsonLogin(String apiKey) throws Exception {
        return mockMvc.perform(post("/dashboard/login").with(csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"" + apiKey + "\"}"));
    }

    private ResponseEntity<String> realJsonLogin(String apiKey) throws Exception {
        ResponseEntity<String> csrfResponse = rest.getForEntity("/dashboard/csrf", String.class);
        JsonNode csrf = objectMapper.readTree(csrfResponse.getBody());
        String sessionCookie = csrfResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";")[0];

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.add(HttpHeaders.COOKIE, sessionCookie);
        headers.add(csrf.get("headerName").asText(), csrf.get("token").asText());
        return rest.postForEntity("/dashboard/login", new HttpEntity<>("{\"apiKey\":\"" + apiKey + "\"}", headers), String.class);
    }

    private static ApiClientDto client(ClientStatus status) {
        return ApiClientDto.builder()
                .id(UUID.randomUUID())
                .companyName("Login Co")
                .status(status)
                .planName("FREE")
                .monthlyQuota(100)
                .rateLimitPerMin(5)
                .build();
    }
}
