package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.billing.entity.Plan;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.entity.DocumentLineItem;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.hamcrest.Matchers.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// GET /api/v1/documents/{id} must return the extracted data in "result",
// the same shape the webhook sends, and "result": null while the document is not processed yet.
class DocumentDetailResultIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private ExtractedDataRepository extractedDataRepository;

    @Test
    void processedDocument_returnsExtractedResult() throws Exception {
        String apiKey = "detail-test-" + UUID.randomUUID();
        ApiClient client = createClient(apiKey);
        Document document = saveDocument(client, DocumentStatus.PROCESSED);

        ExtractedData data = ExtractedData.builder()
                .document(document)
                .vendorName("Aydin Office Supplies")
                .invoiceNumber("INV-2026-00481")
                .invoiceDate(LocalDate.of(2026, 6, 10))
                .dueDate(LocalDate.of(2026, 7, 10))
                .currency("TRY")
                .totalAmount(new BigDecimal("11247.00"))
                .taxAmount(new BigDecimal("1874.50"))
                .overallConfidence(new BigDecimal("0.95"))
                .build();
        DocumentLineItem item = DocumentLineItem.builder()
                .extractedData(data)
                .description("A4 Copy Paper")
                .quantity(new BigDecimal("10"))
                .unitPrice(new BigDecimal("145.00"))
                .lineTotal(new BigDecimal("1450.00"))
                .build();
        data.setLineItems(List.of(item));
        extractedDataRepository.save(data);


        mockMvc.perform(get("/api/v1/documents/" + document.getId())
                .header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PROCESSED")))
                .andExpect(jsonPath("$.result.invoiceNumber", is("INV-2026-00481")))
                .andExpect(jsonPath("$.result.invoiceDate", is("2026-06-10")))
                .andExpect(jsonPath("$.result.confidence", is(0.95)))
                .andExpect(jsonPath("$.result.lineItems.length()", is(1)));
    }

    @Test
    void pendingDocument_returnsNullResult() throws Exception {
        String apiKey = "detail-test-" + UUID.randomUUID();
        ApiClient client = createClient(apiKey);
        Document document = saveDocument(client, DocumentStatus.PENDING);


        mockMvc.perform(get("/api/v1/documents/" + document.getId())
                .header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("PENDING")))
                .andExpect(jsonPath("$", hasKey("result")))
                .andExpect(jsonPath("$.result").value(nullValue()))
                .andExpect(jsonPath("$.warnings", hasSize(0)));
    }

    @Test
    void needsReviewDocument_returnsValidationWarnings() throws Exception {
        String apiKey = "detail-test-" + UUID.randomUUID();
        ApiClient client = createClient(apiKey);
        Document document = saveDocument(client, DocumentStatus.NEEDS_REVIEW);

        ExtractedData data = ExtractedData.builder()
                .document(document)
                .vendorName("Aydin Office Supplies")
                .invoiceNumber("INV-2026-00481")
                .invoiceDate(LocalDate.of(2026, 6, 10))
                .dueDate(LocalDate.of(2026, 7, 10))
                .currency("TRY")
                .totalAmount(new BigDecimal("11247.00"))
                .taxAmount(new BigDecimal("1874.50"))
                .overallConfidence(new BigDecimal("0.40"))
                .validationWarnings(new ArrayList<>(List.of("Low confidence score: 0.40")))
                .build();

        extractedDataRepository.save(data);

        mockMvc.perform(get("/api/v1/documents/" + document.getId())
                .header("X-API-KEY", apiKey))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status", is("NEEDS_REVIEW")))
                .andExpect(jsonPath("$.warnings", hasSize(1)))
                .andExpect(jsonPath("$.warnings[0]", is("Low confidence score: 0.40")));
    }

    private ApiClient createClient(String apiKey) {
        Plan plan = getFreePlan();
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Detail Test Co")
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

    private Document saveDocument(ApiClient client, DocumentStatus status) {
        return documentRepository.save(Document.builder()
                .originalFilename("invoice.png")
                .storagePath("test/invoice.png")
                .status(status)
                .client(client)
                .uploadedAt(OffsetDateTime.now())
                .build());
    }
}
