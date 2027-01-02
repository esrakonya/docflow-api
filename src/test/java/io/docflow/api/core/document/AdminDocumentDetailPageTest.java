package io.docflow.api.core.document;

import io.docflow.api.BaseIntegrationTest;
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

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// The admin detail page must show why a document needs review, not just that it does.
class AdminDocumentDetailPageTest extends BaseIntegrationTest {

    @Autowired
    private ExtractedDataRepository extractedDataRepository;


    @Test
    void detailPage_showsValidationWarnings() throws Exception {
        Document document = saveDocumentNeedingReview();

        mockMvc.perform(get("/admin/dashboard/document/" + document.getId())
                .with(seededAdminSession()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Total does not match the line items plus tax")));

    }

    private Document saveDocumentNeedingReview() {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Admin Document Detail Page Co")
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
                .validationWarnings(new ArrayList<>(List.of("Total does not match the line items plus tax: invoice says 999.00, calculated 118.00.")))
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
