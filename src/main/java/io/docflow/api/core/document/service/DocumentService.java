package io.docflow.api.core.document.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.client.repository.ApiClientRepository;
import io.docflow.api.core.client.service.UsageService;
import io.docflow.api.core.common.entity.OutboxMessage;
import io.docflow.api.core.common.repository.OutboxRepository;
import io.docflow.api.core.document.dto.DocumentUploadResult;
import io.docflow.api.core.document.dto.DocumentUploadedEvent;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.document.repository.DocumentRepository;
import io.docflow.api.core.storage.service.StorageService;
import io.docflow.api.infrastructure.exception.ResourceNotFoundException;
import io.docflow.api.infrastructure.util.FileSanitizer;
import io.docflow.api.infrastructure.util.FileValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentService {

    private final DocumentRepository documentRepository;
    private final ApiClientRepository apiClientRepository;
    private final OutboxRepository outboxRepository;
    private final StorageService storageService;
    private final ObjectMapper objectMapper;
    private final WebhookOutbox webhookOutbox;
    private final UsageService usageService;
    private final WebhookService webhookService;
    private final FileValidator fileValidator;

    public Document getById(UUID id) {
        return documentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Document", "id", id));
    }

    public Document getByIdWithClient(UUID id) {
        return documentRepository.findByIdWithClient(id)
                .orElseThrow(() -> new ResourceNotFoundException("Document", "id", id));
    }

    public Page<Document> findAllByClient(ApiClientDto clientDto, Pageable pageable) {
        ApiClient clientEntity = apiClientRepository.getReferenceById(clientDto.getId());
        return documentRepository.findAllByClient(clientEntity, pageable);
    }

    public Optional<Document> findByIdAndClient(UUID id, ApiClientDto clientDto) {
        ApiClient clientEntity = apiClientRepository.getReferenceById(clientDto.getId());
        return documentRepository.findByIdAndClient(id, clientEntity);
    }

    @Transactional
    public void markAsProcessed(UUID id, OffsetDateTime processedAt) {
        Document doc = getById(id);
        doc.setStatus(DocumentStatus.PROCESSED);
        doc.setProcessedAt(processedAt);
        documentRepository.save(doc);
    }

    @Transactional
    public void markAsNeedReview(UUID id) {
        Document doc = getById(id);
        doc.setStatus(DocumentStatus.NEEDS_REVIEW);
        documentRepository.save(doc);
    }

    @Transactional
    public DocumentUploadResult<Document> uploadSingle(MultipartFile file, String callbackUrl, ApiClientDto clientDto) {
        webhookService.validateCallbackUrl(callbackUrl);
        int remainingQuota = usageService.checkAndReturnRemaining(clientDto);
        Document savedDoc = storeDocument(file, callbackUrl, clientDto);

        return new DocumentUploadResult<>(savedDoc, remainingQuota);
    }

    @Transactional
    public DocumentUploadResult<List<Document>> uploadBatch(List<MultipartFile> files, String callbackUrl, ApiClientDto clientDto) {
        webhookService.validateCallbackUrl(callbackUrl);
        int remainingQuota = usageService.checkAndReturnRemaining(clientDto, files.size());
        List<Document> savedDocuments = new ArrayList<>();

        for (MultipartFile file : files) {
            savedDocuments.add(storeDocument(file, callbackUrl, clientDto));
        }
        return new DocumentUploadResult<>(savedDocuments, remainingQuota);
    }

    /**
     * Marks a document that failed every processing attempt and queues the FAILED webhook in
     * the same transaction. No error details go to the client: they can contain internal
     * information.
     */
    @Transactional
    public void markAsFailed(UUID id) {
        Document doc = getById(id);
        doc.setStatus(DocumentStatus.FAILED);
        documentRepository.save(doc);
        webhookOutbox.queue(doc, DocumentStatus.FAILED, null, List.of());
    }

    @Transactional
    public void updateStatus(UUID id, DocumentStatus status) {
        Document doc = getById(id);
        doc.setStatus(status);
        documentRepository.save(doc);
    }

    private void saveToOutbox(Document doc, String storagePath, String contentType) {
        try {
            DocumentUploadedEvent event = new DocumentUploadedEvent(doc.getId(), storagePath, contentType);
            String payload = objectMapper.writeValueAsString(event);

            outboxRepository.save(OutboxMessage.builder()
                    .topic("document-uploaded")
                    .payload(payload)
                    .createdAt(LocalDateTime.now())
                    .processed(false)
                    .build());
        } catch (JsonProcessingException e) {
            log.error("Outbox serialization error for document: {}", doc.getId());
            throw new RuntimeException("Event serialization failed", e);
        }
    }

    private Document storeDocument(MultipartFile file, String callbackUrl, ApiClientDto clientDto) {
        ApiClient clientEntity = apiClientRepository.getReferenceById(clientDto.getId());

        String safeFilename = FileSanitizer.sanitize(file.getOriginalFilename());
        String storagePath = storageService.store(file);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_ROLLED_BACK) {
                    try {
                        storageService.delete(storagePath);
                    } catch (Exception e) {
                        log.warn("Could not delete orphan file {} after rollback", storagePath, e);
                    }
                }
            }
        });

        Document doc = Document.builder()
                .originalFilename(safeFilename)
                .storagePath(storagePath)
                .status(DocumentStatus.PENDING)
                .uploadedAt(OffsetDateTime.now())
                .client(clientEntity)
                .callbackUrl(callbackUrl)
                .build();
        Document savedDoc = documentRepository.save(doc);

        saveToOutbox(savedDoc, storagePath, fileValidator.detectType(file));

        return savedDoc;
    }
}
