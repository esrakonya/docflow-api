package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * GET /api/v1/documents, the list a client's system pages through. Its JSON shape is part of the
 * API, so it must not depend on how a Spring version happens to write a Page, and a wrong sort
 * parameter is the caller's mistake (400), not a server error.
 */
class DocumentListApiTest extends BaseIntegrationTest {

    @Test
    void theListHasAStableShape() throws Exception {
        String apiKey = "list-test-" + UUID.randomUUID();
        ApiClient client = createClient(apiKey);
        saveDocument(client, "a.png", OffsetDateTime.now().minusHours(1));

        mockMvc.perform(get("/api/v1/documents?page=0&size=20").header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].status", is("PENDING")))
                .andExpect(jsonPath("$.page.size", is(20)))
                .andExpect(jsonPath("$.page.number", is(0)))
                .andExpect(jsonPath("$.page.totalElements", is(1)))
                .andExpect(jsonPath("$.page.totalPages", is(1)))
                // Spring's internal Page fields, which can change between versions
                .andExpect(jsonPath("$", not(hasKey("pageable"))))
                .andExpect(jsonPath("$", not(hasKey("sort"))));
    }

    @Test
    void theDefaultPageSizeIsTwenty() throws Exception {
        String apiKey = "list-test-" + UUID.randomUUID();
        createClient(apiKey);

        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.size", is(20)));
    }

    @Test
    void sortingByUploadTimeWorks() throws Exception {
        String apiKey = "list-test-" + UUID.randomUUID();
        ApiClient client = createClient(apiKey);
        // Saved oldest first, so a query without ORDER BY tends to return the older one first.
        saveDocument(client, "older.png", OffsetDateTime.now().minusHours(2));
        saveDocument(client, "newer.png", OffsetDateTime.now().minusHours(1));

        // The list response carries no file name, so the order is checked by id.
        String newerId = documentRepository.findAll().stream()
                .filter(d -> d.getClient().getId().equals(client.getId()) && "newer.png".equals(d.getOriginalFilename())).findFirst().orElseThrow().getId().toString();
        String olderId = documentRepository.findAll().stream()
                .filter(d -> d.getClient().getId().equals(client.getId()) && "older.png".equals(d.getOriginalFilename())).findFirst().orElseThrow().getId().toString();

        mockMvc.perform(get("/api/v1/documents?sort=uploadedAt,desc").header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id", is(newerId)));
        mockMvc.perform(get("/api/v1/documents?sort=uploadedAt,asc").header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id", is(olderId)));
        // without a sort parameter: newest first
        mockMvc.perform(get("/api/v1/documents").header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id", is(newerId)));
    }

    @ParameterizedTest
    @ValueSource(strings = {"uploadedAt", "processedAt", "status", "originalFilename"})
    void theDocumentedSortFieldsAreAccepted(String field) throws Exception {
        String apiKey = "list-test-" + UUID.randomUUID();
        createClient(apiKey);

        mockMvc.perform(get("/api/v1/documents?sort=" + field + ",desc").header("X-API-KEY", apiKey))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    // a field that does not exist, an internal field, and a path into the client record
    @ValueSource(strings = {"nosuchfield", "storagePath", "client.companyName", "client.name"})
    void anyOtherSortFieldIsABadRequest(String field) throws Exception {
        String apiKey = "list-test-" + UUID.randomUUID();
        createClient(apiKey);

        mockMvc.perform(get("/api/v1/documents?sort=" + field).header("X-API-KEY", apiKey))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("INVALID_PARAMETER")))
                .andExpect(jsonPath("$.message", containsString("uploadedAt, processedAt, status, originalFilename")));
    }

    private ApiClient createClient(String apiKey) {
        Plan plan = getFreePlan();
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("List Test Co")
                .status(ClientStatus.ACTIVE)
                .plan(plan)
                .build());
        when(clientCacheService.getClientByApiKey(apiKey)).thenReturn(Optional.of(ApiClientDto.builder()
                .id(client.getId())
                .companyName(client.getCompanyName())
                .status(ClientStatus.ACTIVE)
                .monthlyQuota(plan.getMonthlyQuota())
                .rateLimitPerMin(plan.getRateLimitPerMin())
                .planName(plan.getName())
                .build()));
        return client;
    }

    private void saveDocument(ApiClient client, String filename, OffsetDateTime uploadedAt) {
        documentRepository.save(Document.builder()
                .originalFilename(filename)
                .storagePath("test/" + filename)
                .status(DocumentStatus.PENDING)
                .client(client)
                .uploadedAt(uploadedAt)
                .build());
    }
}
