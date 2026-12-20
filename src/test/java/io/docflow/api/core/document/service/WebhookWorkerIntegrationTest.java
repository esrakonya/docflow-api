package io.docflow.api.core.document.service;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.testcontainers.shaded.org.awaitility.Awaitility.await;

public class WebhookWorkerIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private KafkaTemplate<String, Object> kafkaTemplate;

    // WebhookService is mocked so no real HTTP request is sent.
    // What we verify: the worker consumes the event and calls sendCallback with the right data.

    @MockitoBean
    private WebhookService webhookService;

    @Test
    void shouldDeliverWebhookWhenEventIsConsumed() {
        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Webhook Test Co")
                .plan(getFreePlan())
                .webhookSecret("test-secret")
                .build());

        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PROCESSED)
                .callbackUrl("https://example.com/hook")
                .client(apiClient)
                .build());

        DocumentWebhookEvent event = new DocumentWebhookEvent(
                document.getId(),
                DocumentStatus.PROCESSED,
                null,
                List.of()
        );

        kafkaTemplate.send("webhook-events", event);

        // The worker consumes asynchronously, so wait until the callback happens.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                verify(webhookService).sendCallback(
                        eq("https://example.com/hook"), eq("test-secret"), any()
                ));
    }
}
