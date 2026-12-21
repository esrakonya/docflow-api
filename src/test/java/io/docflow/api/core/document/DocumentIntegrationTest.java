package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.billing.entity.PlanTier;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.infrastructure.util.HashUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;


import java.time.OffsetDateTime;
import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Security-focused integration tests for Document access.
 * Specifically validates IDOR (Insecure Direct Object Reference) protection,
 * ensuring Client A cannot access Client B's private documents.
 */
@AutoConfigureMockMvc
public class DocumentIntegrationTest extends BaseIntegrationTest {
    @Test
    @DisplayName("Should return 404 when Client A attempts to access Client B's document (IDOR protection)")
    void shouldPreventIDORAccess() throws Exception {
        Plan freePlan = getFreePlan();
        // Create a client A
        String rawKeyA = "key-a-789";
        ApiClient clientA = apiClientRepository.save(ApiClient.builder()
                .companyName("Client A")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());

        when(clientCacheService.getClientByApiKey(rawKeyA))
                .thenReturn(Optional.of(ApiClientDto.builder()
                        .id(clientA.getId())
                        .companyName(clientA.getCompanyName())
                        .status(ClientStatus.ACTIVE)
                        .monthlyQuota(freePlan.getMonthlyQuota())
                        .planName(PlanTier.FREE)
                        .build()));

        // Create a client B
        ApiClient clientB = apiClientRepository.save(ApiClient.builder()
                .companyName("Client B")
                .status(ClientStatus.ACTIVE)
                .plan(freePlan)
                .build());

        Document secretDocB = documentRepository.save(Document.builder()
                .originalFilename("secret-b.pdf")
                .storagePath("/path/to/b")
                .status(DocumentStatus.PENDING)
                .client(clientB)
                .uploadedAt(OffsetDateTime.now())
                .build());

        // Same answer as for a document that does not exist, in the standard error body
        // (README: 404 RESOURCE_NOT_FOUND), so a client can neither tell them apart nor see an empty body.
        mockMvc.perform(get("/api/v1/documents/" + secretDocB.getId())
                .header("X-API-KEY", rawKeyA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        mockMvc.perform(get("/api/v1/documents/" + java.util.UUID.randomUUID())
                .header("X-API-KEY", rawKeyA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
