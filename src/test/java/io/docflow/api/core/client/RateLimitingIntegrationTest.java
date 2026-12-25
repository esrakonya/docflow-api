package io.docflow.api.core.client;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.dto.RateLimitStatus;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.infrastructure.exception.RateLimitExceededException;
import io.docflow.api.infrastructure.util.HashUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration tests for the Rate Limiting mechanism.
 * Validates that the system correctly identifies and blocks excessive requests
 * within a specific time window, returning HTTP 429 (Too Many Requests).
 */
@AutoConfigureMockMvc
class RateLimitingIntegrationTest extends BaseIntegrationTest {
    @Test
    @DisplayName("Should return 429 Too Many Requests when rate limit is exceeded")
    void shouldEnforceRateLimitOnUpload() throws Exception{
        String rawKey = "limit-test-key-123";

        Plan freePlan = getFreePlan();

        when(storageService.store(any())).thenReturn("uploads/test-path.pdf");

        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Limit Test Corporation")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());

        when (clientCacheService.getClientByApiKey(rawKey))
                .thenReturn(Optional.of(ApiClientDto.builder()
                        .id(client.getId())
                        .companyName(client.getCompanyName())
                        .status(ClientStatus.ACTIVE)
                        .monthlyQuota(freePlan.getMonthlyQuota())
                        .planName(PlanTier.FREE)
                        .rateLimitPerMin(freePlan.getRateLimitPerMin())
                        .build()));


        when(rateLimitingService.checkRateLimit(any(ApiClientDto.class)))
                .thenReturn(new RateLimitStatus(10, 2, 42, 0))
                .thenReturn(new RateLimitStatus(10, 1, 41, 0))
                .thenReturn(new RateLimitStatus(10, 0, 40, 0))
                .thenThrow(new RateLimitExceededException("Rate limit exceeded", new RateLimitStatus(10, 0, 99, 39)));

        byte[] pdfBytes = "%PDF-1.5\n%test".getBytes();

        MockMultipartFile file = new MockMultipartFile(
                "file",
                "test.pdf",
                MediaType.APPLICATION_PDF_VALUE,
                pdfBytes
        );


        for (int i = 0; i < 3; i++) {
            mockMvc.perform(multipart("/api/v1/documents/upload")
                    .file(file)
                    .header("X-API-KEY", rawKey))
                    .andExpect(status().isAccepted());
        }

        mockMvc.perform(multipart("/api/v1/documents/upload")
                .file(file)
                .header("X-API-KEY", rawKey))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("RATE_LIMIT_EXCEEDED"))
                .andExpect(header().string("Retry-After", "39"))
                .andExpect(header().string("X-RateLimit-Limit", "10"))
                .andExpect(header().string("X-RateLimit-Remaining", "0"))
                .andExpect(header().string("X-RateLimit-Reset", "99"));
    }

    @Test
    @DisplayName("A successful upload tells the client its per-minute limit, what is left and when it resets")
    void successfulUploadReturnsRateLimitHeaders() throws Exception {
        String rawKey = "limit-headers-key-" + UUID.randomUUID();
        Plan freePlan = getFreePlan();
        when(storageService.store(any())).thenReturn("uploads/test-path.pdf");

        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Header Test Co")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());

        when(clientCacheService.getClientByApiKey(rawKey))
                .thenReturn(Optional.of(ApiClientDto.builder()
                        .id(client.getId())
                        .companyName(client.getCompanyName())
                        .status(ClientStatus.ACTIVE)
                        .monthlyQuota(freePlan.getMonthlyQuota())
                        .planName(PlanTier.FREE)
                        .rateLimitPerMin(freePlan.getRateLimitPerMin())
                        .build()));
        when(rateLimitingService.checkRateLimit(any(ApiClientDto.class)))
                .thenReturn(new RateLimitStatus(10, 7, 42, 0));

        MockMultipartFile file = new MockMultipartFile(
                "file", "test.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.5\n%test".getBytes());

        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(file)
                        .header("X-API-KEY", rawKey))
                .andExpect(status().isAccepted())
                .andExpect(header().string("X-RateLimit-Limit", "10"))
                .andExpect(header().string("X-RateLimit-Remaining", "7"))
                .andExpect(header().string("X-RateLimit-Reset", "42"))
                .andExpect(header().doesNotExist("Retry-After"));
    }

    // A rejected upload still used one request of the window, so it must say so too.
    @Test
    @DisplayName("An upload rejected after the rate limit check still reports the rate limit")
    void rejectedUploadStillReportsRateLimitHeaders() throws Exception {
        String rawKey = "limit-rejected-key-" + UUID.randomUUID();
        Plan freePlan = getFreePlan();
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Rejected Upload Co")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());
        when(clientCacheService.getClientByApiKey(rawKey))
                .thenReturn(Optional.of(ApiClientDto.builder()
                        .id(client.getId())
                        .companyName(client.getCompanyName())
                        .status(ClientStatus.ACTIVE)
                        .monthlyQuota(freePlan.getMonthlyQuota())
                        .planName(PlanTier.FREE)
                        .rateLimitPerMin(freePlan.getRateLimitPerMin())
                        .build()));
        when(rateLimitingService.checkRateLimit(any(ApiClientDto.class)))
                .thenReturn(new RateLimitStatus(10, 3, 42, 0));

        MockMultipartFile notAnInvoice = new MockMultipartFile(
                "file", "note.txt", MediaType.TEXT_PLAIN_VALUE, "not an invoice".getBytes());

        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(notAnInvoice)
                        .header("X-API-KEY", rawKey))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("X-RateLimit-Limit", "10"))
                .andExpect(header().string("X-RateLimit-Remaining", "3"))
                .andExpect(header().string("X-RateLimit-Reset", "42"));
    }

    @Test
    @DisplayName("A successful upload sends each rate limit header once")
    void successfulUploadSendsEachRateLimitHeaderOnce() throws Exception {
        String rawKey = "limit-once-key-" + UUID.randomUUID();
        Plan freePlan = getFreePlan();
        when(storageService.store(any())).thenReturn("uploads/test-path.pdf");
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Header Once Co")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());
        when(clientCacheService.getClientByApiKey(rawKey))
                .thenReturn(Optional.of(ApiClientDto.builder()
                        .id(client.getId())
                        .companyName(client.getCompanyName())
                        .status(ClientStatus.ACTIVE)
                        .monthlyQuota(freePlan.getMonthlyQuota())
                        .planName(PlanTier.FREE)
                        .rateLimitPerMin(freePlan.getRateLimitPerMin())
                        .build()));

        MockMultipartFile file = new MockMultipartFile(
                "file", "test.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.5\n%test".getBytes());

        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(file)
                        .header("X-API-KEY", rawKey))
                .andExpect(status().isAccepted())
                .andExpect(header().stringValues("X-RateLimit-Limit", "10"))
                .andExpect(header().stringValues("X-RateLimit-Remaining", "9"));
    }
}
