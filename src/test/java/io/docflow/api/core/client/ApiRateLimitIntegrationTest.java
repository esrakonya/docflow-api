package io.docflow.api.core.client;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Every API-key endpoint except the two uploads counts against the plan's API limit
 * (FREE 60, PRO 600, ENTERPRISE 3,000 per minute). Uploads keep their own, lower limit.
 * RateLimitingService is mocked here (see BaseIntegrationTest); its counting is tested in
 * RateLimitingServiceTest and RateLimitingRedisIntegrationTest.
 */
class ApiRateLimitIntegrationTest extends BaseIntegrationTest {

    private static final String API_KEY = "api-limit-test-key";
    private ApiClient client;

    @BeforeEach
    void client() {
        Plan free = getFreePlan();
        client = apiClientRepository.save(ApiClient.builder()
                .companyName("Polling Co")
                .status(ClientStatus.ACTIVE)
                .plan(free)
                .build());
        when(clientCacheService.getClientByApiKey(API_KEY)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .monthlyQuota(free.getMonthlyQuota())
                .planName(PlanTier.FREE)
                .rateLimitPerMin(free.getRateLimitPerMin())
                .apiRateLimitPerMin(free.getApiRateLimitPerMin())
                .build()));
    }

    private List<MockHttpServletRequestBuilder> otherApiCalls() {
        return List.of(
                get("/api/v1/documents"),
                get("/api/v1/documents/" + UUID.randomUUID()),
                get("/api/v1/me/usage"),
                get("/api/v1/me/keys"),
                post("/api/v1/me/keys").contentType(MediaType.APPLICATION_JSON).content("{\"label\":\"ci\"}"),
                delete("/api/v1/me/keys/" + UUID.randomUUID()),
                post("/api/v1/billing/portal"),
                post("/api/v1/billing/upgrade").param("targetPlan", "PRO"));
    }

    @Test
    @DisplayName("Every API call other than an upload is counted and carries the X-RateLimit headers")
    void everyOtherApiCallIsCounted() throws Exception {
        when(rateLimitingService.checkApiRateLimit(any())).thenReturn(Optional.of(new RateLimitStatus(60, 41, 30, 0)));

        List<MockHttpServletRequestBuilder> calls = otherApiCalls();
        for (MockHttpServletRequestBuilder call : calls) {
            // The answer itself varies (404 for an unknown id, 409 without a Stripe customer);
            // whatever it is, the call used one from the window.
            mockMvc.perform(call.header("X-API-KEY", API_KEY))
                    .andExpect(header().string("X-RateLimit-Limit", "60"))
                    .andExpect(header().string("X-RateLimit-Remaining", "41"))
                    .andExpect(header().string("X-RateLimit-Reset", "30"));
        }
        verify(rateLimitingService, times(calls.size())).checkApiRateLimit(any());
    }

    @Test
    @DisplayName("Over the API limit: 429 RATE_LIMIT_EXCEEDED with Retry-After")
    void overTheLimitIsRejected() throws Exception {
        when(rateLimitingService.checkApiRateLimit(any())).thenThrow(new RateLimitExceededException(
                "Rate limit exceeded for FREE tier (60 API requests per minute)", new RateLimitStatus(60, 0, 77, 17)));

        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", API_KEY))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(header().string("Retry-After", "17"))
                .andExpect(header().string("X-RateLimit-Reset", "77"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"));
    }

    @Test
    @DisplayName("When the limit cannot be checked (Redis down), the call goes through without headers")
    void redisDownLetsTheCallThrough() throws Exception {
        when(rateLimitingService.checkApiRateLimit(any())).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/me/usage").header("X-API-KEY", API_KEY))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("X-RateLimit-Limit"));
    }

    @Test
    @DisplayName("Uploads use only their own limit, not the API limit")
    void uploadsAreNotCountedTwice() throws Exception {
        when(rateLimitingService.checkRateLimit(any())).thenReturn(new RateLimitStatus(5, 4, 60, 0));
        when(storageService.store(any())).thenReturn("uploads/test.pdf");
        MockMultipartFile pdf = new MockMultipartFile("file", "a.pdf", MediaType.APPLICATION_PDF_VALUE,
                "%PDF-1.5\n%test".getBytes());

        mockMvc.perform(multipart("/api/v1/documents/upload").file(pdf).header("X-API-KEY", API_KEY));
        mockMvc.perform(multipart("/api/v1/documents/upload/batch").file(
                new MockMultipartFile("files", "b.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.5\n%t".getBytes()))
                .header("X-API-KEY", API_KEY));

        verify(rateLimitingService, times(2)).checkRateLimit(any());
        verify(rateLimitingService, never()).checkApiRateLimit(any());
    }

    @Test
    @DisplayName("Browser pages (dashboard, admin) are not API calls and are not counted")
    void browserPagesAreNotCounted() throws Exception {
        mockMvc.perform(get("/dashboard/login"));
        mockMvc.perform(get("/admin/login"));

        verify(rateLimitingService, never()).checkApiRateLimit(any());
    }
}
