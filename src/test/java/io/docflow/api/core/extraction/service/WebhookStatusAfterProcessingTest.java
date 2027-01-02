package io.docflow.api.core.extraction.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.common.repository.OutboxRepository;
import io.docflow.api.core.document.dto.DocumentUploadedEvent;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.document.service.WebhookOutbox;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.IllegalTransactionStateException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

// The webhook after processing carries the document's final status and the warnings that
// explain a NEEDS_REVIEW; a document that fails every attempt is reported too. The webhook
// is written to the outbox in the same transaction as the status, so it can neither be lost
// (status saved, webhook not) nor sent for a status that was rolled back.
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

    // currency is VARCHAR(10): saving this fails inside the persistence transaction.
    private static final String UNSAVABLE_AI_RESPONSE = CONSISTENT_AI_RESPONSE
            .replace("\"currency\":\"TRY\"", "\"currency\":\"NOT-A-CURRENCY-CODE\"");

    @Autowired private DocumentProcessingWorker worker;
    @Autowired private OutboxRepository outboxRepository;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private WebhookOutbox webhookOutbox;

    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @MockitoSpyBean
    @SuppressWarnings("rawtypes")
    private KafkaTemplate kafkaTemplate;

    @Test
    void webhookCarriesFinalStatus() throws Exception {
        Document document = saveDocument("https://client.example/webhook");

        process(document, CONSISTENT_AI_RESPONSE);

        DocumentWebhookEvent event = theOnlyQueuedWebhookFor(document);
        assertThat(event.status()).isEqualTo(DocumentStatus.PROCESSED);
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.PROCESSED);
        assertThat(event.warnings()).isEmpty();
    }

    @Test
    void webhookForNeedsReviewCarriesTheWarnings() throws Exception {
        Document document = saveDocument("https://client.example/webhook");

        process(document, INCONSISTENT_AI_RESPONSE);

        DocumentWebhookEvent event = theOnlyQueuedWebhookFor(document);
        assertThat(event.status()).isEqualTo(DocumentStatus.NEEDS_REVIEW);
        assertThat(event.warnings()).anyMatch(w -> w.startsWith("Total does not match the line items plus tax"));
    }

    // Kafka being down when the webhook is sent must not count as a failed extraction:
    // a rethrow makes Kafka redeliver the upload event and the (paid) AI call runs again.
    @Test
    @SuppressWarnings("unchecked")
    void kafkaDownForTheWebhookDoesNotRepeatTheAiCall() throws Exception {
        Document document = saveDocument("https://client.example/webhook");
        when(storageService.fetch(any())).thenReturn("fake".getBytes());
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(CONSISTENT_AI_RESPONSE);
        doThrow(new RuntimeException("Kafka is down")).when(kafkaTemplate).send(eq("webhook-events"), any());

        assertThatCode(() -> worker.processDocument(uploadedEvent(document), 1)).doesNotThrowAnyException();
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.PROCESSED);
        // Waiting in the outbox until Kafka is back.
        assertThat(theOnlyQueuedWebhookFor(document).status()).isEqualTo(DocumentStatus.PROCESSED);
    }

    @Test
    @SuppressWarnings("unchecked")
    void noWebhookIsQueuedWhenTheResultIsNotSaved() {
        Document document = saveDocument("https://client.example/webhook");
        when(storageService.fetch(any())).thenReturn("fake".getBytes());
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(UNSAVABLE_AI_RESPONSE);

        assertThatThrownBy(() -> worker.processDocument(uploadedEvent(document), 1));

        assertThat(queuedWebhooksFor(document)).isEmpty();
    }

    @Test
    void documentThatFailsEveryAttemptIsReportedAsFailed() throws Exception {
        Document document = saveDocument("https://client.example/webhook");

        worker.handleDlt(uploadedEvent(document));

        DocumentWebhookEvent event = theOnlyQueuedWebhookFor(document);
        assertThat(event.status()).isEqualTo(DocumentStatus.FAILED);
        assertThat(event.result()).isNull();
        assertThat(event.warnings()).isEmpty();
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
    }

    @Test
    void failedDocumentWithoutCallbackUrlQueuesNoWebhook() {
        Document document = saveDocument(null);

        worker.handleDlt(uploadedEvent(document));

        assertThat(queuedWebhooksFor(document)).isEmpty();
        assertThat(documentRepository.findById(document.getId()).orElseThrow().getStatus())
                .isEqualTo(DocumentStatus.FAILED);
    }

    // A webhook queued outside a transaction could be saved without its status change.
    @Test
    void queueingAWebhookOutsideATransactionIsRefused() {
        Document document = saveDocument("https://client.example/webhook");

        assertThatThrownBy(() -> webhookOutbox.queue(document, DocumentStatus.PROCESSED, null, List.of()))
                .isInstanceOf(IllegalTransactionStateException.class);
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
    private void process(Document document, String aiResponse) {
        when(storageService.fetch(any())).thenReturn("fake".getBytes());
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(aiResponse);

        worker.processDocument(uploadedEvent(document), 1);
    }

    private DocumentUploadedEvent uploadedEvent(Document document) {
        return new DocumentUploadedEvent(document.getId(), "test/invoice.pdf", "application/pdf");
    }

    private List<DocumentWebhookEvent> queuedWebhooksFor(Document document) {
        return outboxRepository.findAll().stream()
                .filter(m -> m.getTopic().equals("webhook-events"))
                .filter(m -> m.getPayload().contains(document.getId().toString()))
                .map(m -> {
                    try {
                        return objectMapper.readValue(m.getPayload(), DocumentWebhookEvent.class);
                    } catch (JsonProcessingException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .toList();
    }

    private DocumentWebhookEvent theOnlyQueuedWebhookFor(Document document) {
        List<DocumentWebhookEvent> queued = queuedWebhooksFor(document);
        assertThat(queued).hasSize(1);
        return queued.getFirst();
    }
}
