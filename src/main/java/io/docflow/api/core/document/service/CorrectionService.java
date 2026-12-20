package io.docflow.api.core.document.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.core.common.entity.OutboxMessage;
import io.docflow.api.core.common.repository.OutboxRepository;
import io.docflow.api.core.document.dto.DocumentWebhookEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.core.extraction.dto.ExtractionCorrectionRequest;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.mapper.ExtractionMapper;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import io.docflow.api.core.extraction.validator.ExtractionValidator;
import io.docflow.api.infrastructure.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CorrectionService {

    private final ExtractedDataRepository repository;
    private final ExtractionMapper extractionMapper;
    private final ExtractionValidator extractionValidator;
    private final DocumentService documentService;
    private final OutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public void correctData(UUID documentId, ExtractionCorrectionRequest request) {
        log.info("Applying manual correction for document: {}", documentId);

        ExtractedData data = repository.findByDocumentId(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document", "documentId", documentId));

        data.applyCorrection(request);

        ExtractedInvoiceData corrected = extractionMapper.toDto(data);
        ExtractionValidator.ValidationResult validation = extractionValidator.validate(corrected);
        data.setValidationWarnings(validation.warnings());

        repository.save(data);
        documentService.markAsProcessed(data.getDocument().getId(), OffsetDateTime.now());
        queueWebhook(data.getDocument(), corrected, validation.warnings());

        log.info("Corrected extraction for document {}. Version is now: {}", documentId, data.getVersion());
    }

    // Written to the outbox in the same transaction, so the client is only notified
    // if the correction is actually committed.
    private void queueWebhook(Document document, ExtractedInvoiceData corrected, List<String> warnings) {
        if (document.getCallbackUrl() == null || document.getCallbackUrl().isBlank()) {
            return;
        }

        DocumentWebhookEvent event = new DocumentWebhookEvent(document.getId(), DocumentStatus.PROCESSED, corrected, warnings);

        try {
            outboxRepository.save(OutboxMessage.builder()
                    .topic("webhook-events")
                    .payload(objectMapper.writeValueAsString(event))
                    .createdAt(LocalDateTime.now())
                    .processed(false)
                    .build());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize webhook for document " + document.getId(), e);
        }
    }
}
