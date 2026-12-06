package io.docflow.api.core.extraction.service;

import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.mapper.ExtractionMapper;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ExtractionResultService {

    private final ExtractedDataRepository extractedDataRepository;
    private final ExtractionMapper extractionMapper;

    @Transactional(readOnly = true)
    public Optional<ExtractedInvoiceData> findByDocumentId(UUID documentId) {
        return extractedDataRepository.findByDocumentIdWithItems(documentId)
                .map(extractionMapper::toDto);
    }

    @Transactional(readOnly = true)
    public List<String> findWarningsByDocumentId(UUID documentId) {
        return extractedDataRepository.findByDocumentId(documentId)
                .map(ExtractedData::getValidationWarnings)
                .orElse(List.of());
    }
}
