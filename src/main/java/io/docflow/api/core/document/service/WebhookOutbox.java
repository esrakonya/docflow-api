package io.docflow.api.core.document.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.core.common.entity.OutboxMessage;
import io.docflow.api.core.common.repository.OutboxRepository;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Queues a webhook in the outbox. OutboxRelay sends it to Kafka within a few seconds.
 * <p>
 * MANDATORY: it must run inside the transaction that changes the document's status, so the
 * status and its webhook are saved together or not at all. Sending to Kafka directly after
 * the commit could lose the webhook (Kafka down, app stopped in between).
 */
@Component
@RequiredArgsConstructor
public class WebhookOutbox {

    static final String TOPIC = "webhook-events";

    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY)
    public void queue(Document document, DocumentStatus status, ExtractedInvoiceData result, List<String> warnings) {
        if (document.getCallbackUrl() == null || document.getCallbackUrl().isBlank()) {
            return;
        }

        DocumentWebhookEvent event = new DocumentWebhookEvent(document.getId(), status, result, warnings);

        try {
            outboxRepository.save(OutboxMessage.builder()
                    .topic(TOPIC)
                    .payload(objectMapper.writeValueAsString(event))
                    .createdAt(OffsetDateTime.now())
                    .processed(false)
                    .build());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize webhook for document " + document.getId(), e);
        }
    }
}
