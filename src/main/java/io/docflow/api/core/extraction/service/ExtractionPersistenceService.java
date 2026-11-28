package io.docflow.api.core.extraction.service;

import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.service.DocumentService;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.mapper.ExtractionMapper;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import io.docflow.api.core.extraction.validator.ExtractionValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class ExtractionPersistenceService {

    private final ExtractedDataRepository extractedDataRepository;
    private final ExtractionValidator extractionValidator;
    private final ExtractionMapper extractionMapper;
    private final DocumentService documentService;

    @Transactional
    public void save(UUID documentId, ExtractedInvoiceData dto, String rawJson) {
        extractedDataRepository.findByDocumentId(documentId)
                .ifPresent(oldData -> {
                    log.info("Clearing old extraction data for document: {}", documentId);
                    extractedDataRepository.delete(oldData);
                    extractedDataRepository.flush();
                });

        ExtractionValidator.ValidationResult validation = extractionValidator.validate(dto);

        ExtractedData entity = extractionMapper.toEntity(dto);

        Document doc = documentService.getById(documentId);
        entity.setDocument(doc);
        entity.setRawLlmResponse(rawJson);
        entity.setValidationWarnings(validation.warnings());

        if (entity.getLineItems() != null) {
            entity.getLineItems().forEach(item -> item.setExtractedData(entity));
        }

        extractedDataRepository.save(entity);

        if (validation.isValid()) {
            documentService.markAsProcessed(documentId, OffsetDateTime.now());
            log.info("Document processed successfully: {}", documentId);
        } else {
            documentService.markAsNeedReview(documentId);
            log.warn("Document requires manual review (NEEDS_REVIEW): {}", documentId);
        }
    }
}
