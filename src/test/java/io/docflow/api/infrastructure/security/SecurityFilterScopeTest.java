package io.docflow.api.infrastructure.security;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Each authentication filter must only run inside its own security chain. As @Components,
 * Spring Boot also registered them as servlet filters for every request, so the JWT filter
 * judged requests that the API key chain had already let in, and the other way round.
 * Runs against the real server, because that registration is what is being tested.
 */
class SecurityFilterScopeTest extends BaseIntegrationTest {

    @Autowired private TestRestTemplate rest;

    @Test
    void apiKeyRequestIsNotJudgedByTheJwtFilter() {
        String apiKey = "scope-test-" + UUID.randomUUID();
        Plan plan = getFreePlan();
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Scope Test Co")
                .status(ClientStatus.ACTIVE)
                .plan(plan)
                .build());
        stubClient(apiKey, client, plan);

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-API-KEY", apiKey);
        // Some HTTP clients and proxies add their own Authorization header.
        headers.setBearerAuth("not-a-jwt");

        ResponseEntity<String> response = rest.exchange("/api/v1/documents", HttpMethod.GET,
                new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void adminRequestIsNotJudgedByTheApiKeyFilter() {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(seededAdminToken());
        headers.set("X-API-KEY", "not-a-key-" + UUID.randomUUID());
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> response = rest.exchange(
                "/api/v1/admin/documents/" + UUID.randomUUID() + "/correction", HttpMethod.PUT,
                new HttpEntity<>("""
                        {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
                         "totalAmount":118.00,"taxAmount":18.00,"currency":"TRY"}
                        """, headers), String.class);

        // 404: let in, and the document does not exist.
        assertThat(response.getStatusCode().value()).isEqualTo(404);
    }

    private void stubClient(String apiKey, ApiClient client, Plan plan) {
        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .monthlyQuota(plan.getMonthlyQuota())
                .planName(plan.getName())
                .rateLimitPerMin(plan.getRateLimitPerMin())
                .build()));
    }
}
