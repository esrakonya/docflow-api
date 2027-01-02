package io.docflow.api.core.document.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.entity.ClientStatus;
import io.docflow.api.core.common.entity.OutboxMessage;
import io.docflow.api.core.common.repository.OutboxRepository;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.dto.ExtractionCorrectionRequest;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

// A human correction closes the review loop: the validator runs again and refreshes the warnings,
// but the document becomes PROCESSED either way, because a person has approved the data.
class CorrectionServiceIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CorrectionService correctionService;

    @Autowired
    private ExtractedDataRepository extractedDataRepository;

    @Test
    void consistentCorrection_marksProcessedAndClearsWarnings() {
        // Line items 100.00 + tax 18.00 = 118.00, but the AI read the total as 999.00.
        ExtractedData data = saveDocumentNeedingReview(null);

        ExtractionCorrectionRequest correction = new ExtractionCorrectionRequest(
                "Test Store", "INV-1", LocalDate.of(2026, 11, 1),
                new BigDecimal("118.00"), new BigDecimal("18.00"), "TRY");

        correctionService.correctData(data.getDocument().getId(), correction);


        DocumentStatus status = documentRepository.findById(data.getDocument().getId()).orElseThrow().getStatus();
        assertThat(status).isEqualTo(DocumentStatus.PROCESSED);

        List<String> warnings = extractedDataRepository.findById(data.getId()).orElseThrow().getValidationWarnings();
        assertThat(warnings).isEmpty();
    }

    @Test
    void inconsistentCorrection_stillMarksProcessedButKeepsWarning() {
        ExtractedData data = saveDocumentNeedingReview(null);

        // The admin approves 110.00, which still doesn't match 100.00 + 18.00.
        ExtractionCorrectionRequest correction = new ExtractionCorrectionRequest(
                "Test Store", "INV-1", LocalDate.of(2026, 11, 1),
                new BigDecimal("110.00"), new BigDecimal("18.00"), "TRY");


        correctionService.correctData(data.getDocument().getId(), correction);
        DocumentStatus status = documentRepository.findById(data.getDocument().getId()).orElseThrow().getStatus();
        assertThat(status).isEqualTo(DocumentStatus.PROCESSED);

        List<String> warnings = extractedDataRepository.findById(data.getId()).orElseThrow().getValidationWarnings();
        assertThat(warnings).anyMatch(w -> w.startsWith("Total does not match the line items plus tax"));

    }

    @Test
    void correctionWithCallbackUrl_queuesWebhookInOutbox() throws Exception {
        ExtractedData data = saveDocumentNeedingReview("https://client.example/webhook");
        UUID documentId = data.getDocument().getId();

        ExtractionCorrectionRequest correction = new ExtractionCorrectionRequest(
                "Test Store", "INV-1", LocalDate.of(2026, 11, 1),
                new BigDecimal("118.00"), new BigDecimal("18.00"), "TRY");

        correctionService.correctData(documentId, correction);

        OutboxMessage message = outboxRepository.findAll().stream()
                .filter(m -> m.getTopic().equals("webhook-events"))
                .filter(m -> m.getPayload().contains(documentId.toString()))
                .findFirst()
                .orElseThrow();

        DocumentWebhookEvent event = objectMapper.readValue(message.getPayload(), DocumentWebhookEvent.class);
        assertThat(event.status()).isEqualTo(DocumentStatus.PROCESSED);
        assertThat(event.result().totalAmount()).isEqualByComparingTo(new BigDecimal("118.00"));
    }

    @Test
    void webhookAfterCorrectionCarriesTheWarningsThatStillApply() throws Exception {
        ExtractedData data = saveDocumentNeedingReview("https://client.example/webhook");
        UUID documentId = data.getDocument().getId();

        // 110.00 still doesn't match 100.00 + 18.00.
        ExtractionCorrectionRequest correction = new ExtractionCorrectionRequest(
                "Test Store", "INV-1", LocalDate.of(2026, 11, 1),
                new BigDecimal("110.00"), new BigDecimal("18.00"), "TRY");

        correctionService.correctData(documentId, correction);

        OutboxMessage message = outboxRepository.findAll().stream()
                .filter(m -> m.getTopic().equals("webhook-events"))
                .filter(m -> m.getPayload().contains(documentId.toString()))
                .findFirst()
                .orElseThrow();

        DocumentWebhookEvent event = objectMapper.readValue(message.getPayload(), DocumentWebhookEvent.class);
        List<String> stored = extractedDataRepository.findById(data.getId()).orElseThrow().getValidationWarnings();
        assertThat(event.warnings())
                .anyMatch(w -> w.startsWith("Total does not match the line items plus tax"))
                .isEqualTo(stored);
    }

    @Test
    void correctionWithoutCallbackUrl_queuesNothing() {
        ExtractedData data = saveDocumentNeedingReview(null);
        UUID documentId = data.getDocument().getId();

        ExtractionCorrectionRequest correction = new ExtractionCorrectionRequest(
                "Test Store", "INV-1", LocalDate.of(2026, 11, 1),
                new BigDecimal("118.00"), new BigDecimal("18.00"), "TRY");

        correctionService.correctData(documentId, correction);

        List<OutboxMessage> webhooks = outboxRepository.findAll().stream()
                .filter(m -> m.getTopic().equals("webhook-events"))
                .filter(m -> m.getPayload().contains(documentId.toString()))
                .toList();

        assertThat(webhooks).isEmpty();
    }

    private ExtractedData saveDocumentNeedingReview(String callbackUrl) {
        ApiClient client = apiClientRepository.save(ApiClient.builder()
                .companyName("Review Test Co")
                .status(ClientStatus.ACTIVE)
                .plan(getFreePlan())
                .build());

        Document document = documentRepository.save(Document.builder()
                .callbackUrl(callbackUrl)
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
                .validationWarnings(new ArrayList<>(List.of(
                        "Low confidence score: 0.40",
                        "Total does not match the line items plus tax: invoice says 999.00, calculated 118.00.")))
                .build();
        data.setLineItems(new ArrayList<>(List.of(DocumentLineItem.builder()
                .extractedData(data)
                .description("Item")
                .quantity(new BigDecimal("1"))
                .unitPrice(new BigDecimal("100.00"))
                .lineTotal(new BigDecimal("100.00"))
                .build())));
        return extractedDataRepository.save(data);
    }
}
