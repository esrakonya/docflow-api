package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.entity.DocumentLineItem;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import io.docflow.api.infrastructure.security.JwtService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Admins only ever see document ids (admin pages, API responses, logs),
// so corrections are addressed by document id.
class DocumentCorrectionEndpointTest extends BaseIntegrationTest {

    private static final String CORRECTION_JSON = """
            {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
             "totalAmount":118.00,"taxAmount":18.00,"currency":"TRY"}
            """;

    @Autowired
    private ExtractedDataRepository extractedDataRepository;

    @Autowired
    private JwtService jwtService;

    @Value("${app.admin.username}")
    private String adminUsername;

    @Test
    void correctionByDocumentId_marksDocumentProcessed() throws Exception {
        Document document = saveDocumentNeedingReview();

        // TODO 1: PUT /api/v1/admin/documents/{documentId}/correction isteği at ve 204 bekle.
        //         - Adres: "/api/v1/admin/documents/" + document.getId() + "/correction"
        //         - Header: .header("Authorization", "Bearer " + adminToken())
        //         - Gövde:  .contentType(MediaType.APPLICATION_JSON).content(CORRECTION_JSON)
        //         - Beklenti: status().isNoContent()
        //         İpucu: mockMvc.perform(put(...).header(...).contentType(...).content(...)).andExpect(...)
        mockMvc.perform(put("/api/v1/admin/documents/" + document.getId() + "/correction")
                .header("Authorization", "Bearer " + adminToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(CORRECTION_JSON))
                .andExpect(status().isNoContent());

        // TODO 2: Belgenin durumunun PROCESSED olduğunu doğrula (dünkü testteki gibi).
        DocumentStatus status = documentRepository.findById(document.getId()).orElseThrow().getStatus();
        assertThat(status).isEqualTo(DocumentStatus.PROCESSED);
    }

    @Test
    void correctionForUnknownDocument_returns404() throws Exception {
        // TODO 3: Rastgele bir belge id'siyle (UUID.randomUUID()) aynı isteği at ve 404 bekle.
        //         İpucu: status().isNotFound()
        mockMvc.perform(put("/api/v1/admin/documents/" + UUID.randomUUID() + "/correction")
                        .header("Authorization", "Bearer " + adminToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CORRECTION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    private String adminToken() {
        // The same token /api/v1/auth/login issues for the admin seeded from application-test.yml.
        return jwtService.generateToken(adminUsername);
    }

    private Document saveDocumentNeedingReview() {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Correction Endpoint Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());
        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.png")
                .storagePath("test/invoice.png")
                .status(DocumentStatus.NEEDS_REVIEW)
                .client(client)
                .uploadedAt(OffsetDateTime.now())
                .build());
        ExtractedData data = ExtractedData.builder()
                .document(document)
                .vendorName("Test Store")
                .invoiceNumber("INV-1")
                .invoiceDate(LocalDate.of(2026, 11, 1))
                .currency("TRY")
                .totalAmount(new BigDecimal("999.00"))
                .taxAmount(new BigDecimal("18.00"))
                .overallConfidence(new BigDecimal("0.40"))
                .build();
        data.setLineItems(new ArrayList<>(List.of(DocumentLineItem.builder()
                .extractedData(data)
                .description("Item")
                .quantity(new BigDecimal("1"))
                .unitPrice(new BigDecimal("100.00"))
                .lineTotal(new BigDecimal("100.00"))
                .build())));
        extractedDataRepository.save(data);
        return document;
    }
}
