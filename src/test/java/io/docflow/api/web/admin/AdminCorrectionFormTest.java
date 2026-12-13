package io.docflow.api.web.admin;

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
import org.springframework.beans.factory.annotation.Value;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AdminCorrectionFormTest extends BaseIntegrationTest {

    @Autowired
    private ExtractedDataRepository extractedDataRepository;
    @Value("${app.admin.username}") private String adminUsername;

    @Test
    void detailPageShowsPrefilledCorrectionForm() throws Exception {
        Document document = saveDocumentNeedingReview();

        mockMvc.perform(get("/admin/dashboard/document/" + document.getId())
                        .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("name=\"vendorName\"")))
                .andExpect(content().string(containsString("value=\"Test Store\"")));
    }

    @Test
    void submittingFormCorrectsDocument() throws Exception {
        Document document = saveDocumentNeedingReview();

        mockMvc.perform(post("/admin/dashboard/document/" + document.getId() + "/correction")
                        .param("vendorName", "Aydin Office Supplies")
                        .param("invoiceNumber", "INV-1")
                        .param("invoiceDate", "2026-11-01")
                        .param("totalAmount", "118.00")
                        .param("taxAmount", "18.00")
                        .param("currency", "TRY")
                        .with(csrf())
                        .with(user(adminUsername).roles("ADMIN")))
                .andExpect(redirectedUrl("/admin/dashboard/document/" + document.getId()));

        ExtractedData saved = extractedDataRepository.findByDocumentId(document.getId()).orElseThrow();
        assertThat(saved.getVendorName()).isEqualTo("Aydin Office Supplies");
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.PROCESSED);
    }

    @Test
    void formWithoutCsrfTokenIsRejected() throws Exception {
        Document document = saveDocumentNeedingReview();

        mockMvc.perform(post("/admin/dashboard/document/" + document.getId() + "/correction")
                        .param("vendorName", "Attacker Inc")
                        .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isForbidden());

        ExtractedData unchanged = extractedDataRepository.findByDocumentId(document.getId()).orElseThrow();
        assertThat(unchanged.getVendorName()).isEqualTo("Test Store");
    }

    @Test
    void blankVendorNameIsRejectedAndNothingChanges() throws Exception {
        Document document = saveDocumentNeedingReview();

        mockMvc.perform(post("/admin/dashboard/document/" + document.getId() + "/correction")
                        .param("vendorName", "")
                        .param("invoiceNumber", "INV-1")
                        .param("invoiceDate", "2026-11-01")
                        .param("totalAmount", "118.00")
                        .param("taxAmount", "18.00")
                        .param("currency", "TRY")
                        .with(csrf())
                        .with(user(adminUsername).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("are required")));

        ExtractedData unchanged = extractedDataRepository.findByDocumentIdWithItems(document.getId()).orElseThrow();
        assertThat(unchanged.getVendorName()).isEqualTo("Test Store");
    }

    private Document saveDocumentNeedingReview() {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Admin Correction Detail Page Co")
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
                .validationWarnings(new ArrayList<>(List.of("Mathematical inconsistency! Extracted: 999.00, Calculated: 118.00")))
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
