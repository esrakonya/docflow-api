package io.docflow.api.core.extraction.service;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.document.dto.DocumentUploadedEvent;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;


import java.time.OffsetDateTime;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

// The webhook sent after processing must carry the document's final status,
// not the status it had when the worker picked it up, and the warnings that
// explain a NEEDS_REVIEW. A document that fails every attempt must be reported too.
class WebhookStatusAfterProcessingTest extends BaseIntegrationTest {

    // 500.00 does not match 100.00 + 18.00, so the document needs review.
    private static final String INCONSISTENT_AI_RESPONSE = """
              {"vendorName":"Test Store","invoiceNumber":"INV-2","invoiceDate":"2026-11-01",
               "dueDate":"2026-11-30","currency":"TRY","totalAmount":500.00,"taxAmount":18.00,
               "lineItems":[{"description":"Item","quantity":1,"unitPrice":100.00,"lineTotal":100.00}],
               "confidence":0.99}
              """;

    private static final String CONSISTENT_AI_RESPONSE = """                                                                                                                  
              {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",                                                                                    
               "dueDate":"2026-11-30","currency":"TRY","totalAmount":118.00,"taxAmount":18.00,                                                                                  
               "lineItems":[{"description":"Item","quantity":1,"unitPrice":100.00,"lineTotal":100.00}],                                                                         
               "confidence":0.99}                                                                                                                                               
              """;

    @Autowired
    private DocumentProcessingWorker worker;

    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @MockitoSpyBean
    @SuppressWarnings("rawtypes")
    private KafkaTemplate kafkaTemplate;

    @Test
    void webhookCarriesFinalStatus() {
        Document document = saveDocument("https://client.example/webhook");

        DocumentWebhookEvent event = process(document, CONSISTENT_AI_RESPONSE);
        DocumentStatus dbStatus = documentRepository.findById(document.getId()).orElseThrow().getStatus();

        assertThat(event.status()).isEqualTo(DocumentStatus.PROCESSED);
        assertThat(dbStatus).isEqualTo(DocumentStatus.PROCESSED);
        assertThat(event.warnings()).isEmpty();
    }

    @Test
    void webhookForNeedsReviewCarriesTheWarnings() {
        Document document = saveDocument("https://client.example/webhook");

        DocumentWebhookEvent event = process(document, INCONSISTENT_AI_RESPONSE);

        assertThat(event.status()).isEqualTo(DocumentStatus.NEEDS_REVIEW);
        assertThat(event.warnings()).anyMatch(w -> w.contains("Mathematical inconsistency"));
    }

    @Test
    void documentThatFailsEveryAttemptIsReportedAsFailed() {
        Document document = saveDocument("https://client.example/webhook");

        worker.handleDlt(uploadedEvent(document));

        DocumentWebhookEvent event = sentWebhookFor(document);
        assertThat(event.status()).isEqualTo(DocumentStatus.FAILED);
        assertThat(event.result()).isNull();
        assertThat(event.warnings()).isEmpty();
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void failedDocumentWithoutCallbackUrlSendsNoWebhook() {
        Document document = saveDocument(null);

        worker.handleDlt(uploadedEvent(document));

        verify(kafkaTemplate, never()).send(eq("webhook-events"), any());
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
    }

    private Document saveDocument(String callbackUrl) {
        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Webhook Test Co")
                .plan(getFreePlan())
                .build());

        return documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PENDING)
                .client(apiClient)
                .callbackUrl(callbackUrl)
                .uploadedAt(OffsetDateTime.now())
                .build());
    }

    @SuppressWarnings("unchecked")
    private DocumentWebhookEvent process(Document document, String aiResponse) {
        when(storageService.fetch(any())).thenReturn("fake".getBytes());
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(aiResponse);

        worker.processDocument(uploadedEvent(document), 1);

        return sentWebhookFor(document);
    }

    private DocumentUploadedEvent uploadedEvent(Document document) {
        return new DocumentUploadedEvent(document.getId(), "test/invoice.pdf", "application/pdf");
    }

    @SuppressWarnings("unchecked")
    private DocumentWebhookEvent sentWebhookFor(Document document) {
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(kafkaTemplate, atLeastOnce()).send(eq("webhook-events"), sent.capture());
        return sent.getAllValues().stream()
                .map(DocumentWebhookEvent.class::cast)
                .filter(e -> e.documentId().equals(document.getId()))
                .findFirst()
                .orElseThrow();
    }
}
