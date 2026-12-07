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
// not the status it had when the worker picked it up.
class WebhookStatusAfterProcessingTest extends BaseIntegrationTest {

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
    @SuppressWarnings("unchecked")
    void webhookCarriesFinalStatus() {

        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Webhook Test Co")
                .plan(getFreePlan())
                .build());

        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PENDING)
                .client(apiClient)
                .callbackUrl("https://client.example/webhook")
                .uploadedAt(OffsetDateTime.now())
                .build());

        when(storageService.fetch(any())).thenReturn("fake".getBytes());
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(CONSISTENT_AI_RESPONSE);

        worker.processDocument(
                new DocumentUploadedEvent(document.getId(), "test/invoice.pdf", "application/pdf"), 1);

        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(kafkaTemplate, atLeastOnce()).send(eq("webhook-events"), sent.capture());
        DocumentWebhookEvent event = sent.getAllValues().stream()
                .map(DocumentWebhookEvent.class::cast)
                .filter(e -> e.documentId().equals(document.getId()))
                .findFirst()
                .orElseThrow();
        DocumentStatus dbStatus = documentRepository.findById(document.getId()).orElseThrow().getStatus();

        // TODO 3: event.status() PROCESSED olmalı
        // TODO 4: (koruma) veritabanındaki belgenin durumu da PROCESSED olmalı
        assertThat(event.status()).isEqualTo(DocumentStatus.PROCESSED);
        assertThat(dbStatus).isEqualTo(DocumentStatus.PROCESSED);
    }
}
