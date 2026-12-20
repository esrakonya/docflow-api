package io.docflow.api.core.document.dto;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DocumentWebhookEventTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    // Events written before `warnings` existed can still be waiting in Kafka or in the
    // outbox table when a new version starts. They must not reach clients as null.
    @Test
    void eventQueuedBeforeWarningsExistedIsReadWithAnEmptyList() throws Exception {
        String oldPayload = """
                {"documentId":"%s","status":"PROCESSED","result":null}
                """.formatted(UUID.randomUUID());

        DocumentWebhookEvent event = objectMapper.readValue(oldPayload, DocumentWebhookEvent.class);

        assertThat(event.warnings()).isEmpty();
    }

    @Test
    void warningsAreAlwaysInThePayload() throws Exception {
        DocumentWebhookEvent event = new DocumentWebhookEvent(
                UUID.randomUUID(), DocumentStatus.FAILED, null, null);

        String json = objectMapper.writeValueAsString(event);

        assertThat(json).contains("\"warnings\":[]");
    }

    @Test
    void warningsArePassedThrough() {
        DocumentWebhookEvent event = new DocumentWebhookEvent(
                UUID.randomUUID(), DocumentStatus.NEEDS_REVIEW, null, List.of("Vendor name not found."));

        assertThat(event.warnings()).containsExactly("Vendor name not found.");
    }
}
