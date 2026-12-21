package io.docflow.api.core.document.service;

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

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CorrectionService {

    private final ExtractedDataRepository repository;
    private final ExtractionMapper extractionMapper;
    private final ExtractionValidator extractionValidator;
    private final DocumentService documentService;
    private final WebhookOutbox webhookOutbox;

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
        // Same transaction as the correction: no webhook for a correction that is rolled back.
        webhookOutbox.queue(data.getDocument(), DocumentStatus.PROCESSED, corrected, validation.warnings());

        log.info("Corrected extraction for document {}. Version is now: {}", documentId, data.getVersion());
    }
}
