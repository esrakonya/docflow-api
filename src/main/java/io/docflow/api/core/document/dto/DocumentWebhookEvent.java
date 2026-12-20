package io.docflow.api.core.document.dto;

import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;

import java.util.List;
import java.util.UUID;

/**
 * The body POSTed to a client's callbackUrl.
 *
 * @param result   the extracted data; null when the document FAILED
 * @param warnings the checks the data failed (why a document is NEEDS_REVIEW); never null
 */
public record DocumentWebhookEvent(
        UUID documentId,
        DocumentStatus status,
        ExtractedInvoiceData result,
        List<String> warnings
) {
    public DocumentWebhookEvent {
        // Events queued before this field existed are read with warnings == null.
        warnings = warnings == null ? List.of() : List.copyOf(warnings);
    }
}
