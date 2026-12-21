package io.docflow.api.infrastructure.exception;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The storage error's own message names the storage system ("S3/MinIO"); that belongs
// in the server log, not in the response a client sees.
class StorageErrorResponseTest extends BaseIntegrationTest {

    @Test
    void storageFailureDoesNotTellTheClientWhatStorageIsUsed() throws Exception {
        String apiKey = "storage-error-" + UUID.randomUUID();
        Plan plan = getFreePlan();
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Storage Error Co")
                .status(ClientStatus.ACTIVE)
                .plan(plan)
                .build());
        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .monthlyQuota(plan.getMonthlyQuota())
                .planName(plan.getName())
                .rateLimitPerMin(plan.getRateLimitPerMin())
                .build()));
        when(storageService.store(any()))
                .thenThrow(new StorageException("Could not upload file to S3/MinIO!", new RuntimeException("bucket gone")));

        mockMvc.perform(multipart("/api/v1/documents/upload")
                        .file(new MockMultipartFile("file", "invoice.pdf", MediaType.APPLICATION_PDF_VALUE, "%PDF-1.5\n%test".getBytes()))
                        .header("X-API-KEY", apiKey))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("STORAGE_ERROR"))
                .andExpect(jsonPath("$.details", empty()))
                .andExpect(content().string(not(containsString("MinIO"))));
    }
}
