package io.docflow.api.core.document.controller;

import io.docflow.api.core.client.dto.ApiClientDto;
import io.docflow.api.core.client.service.RateLimitingService;
import io.docflow.api.core.document.dto.DocumentUploadResult;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.mapper.DocumentMapper;
import io.docflow.api.core.document.service.DocumentService;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.core.extraction.service.ExtractionResultService;
import io.docflow.api.infrastructure.exception.InvalidParameterException;
import io.docflow.api.infrastructure.exception.ResourceNotFoundException;
import io.docflow.api.infrastructure.util.FileValidator;
import io.docflow.api.infrastructure.util.RateLimitHeaders;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/documents")
@RequiredArgsConstructor
public class DocumentController {

    /** The fields a client may sort its document list by. Anything else would sort by internal columns or fail. */
    static final List<String> SORT_FIELDS = List.of("uploadedAt", "processedAt", "status", "originalFilename");

    private final DocumentService documentService;
    private final ExtractionResultService extractionResultService;
    private final RateLimitingService rateLimitingService;
    private final DocumentMapper documentMapper;
    private final FileValidator fileValidator;

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadDocument(
            @RequestParam("file")MultipartFile file,
            @RequestParam(value = "callbackUrl", required = false) String callbackUrl,
            HttpServletResponse response
    ) {
        ApiClientDto currentClient = getCurrentClient();

        RateLimitHeaders.apply(response, rateLimitingService.checkRateLimit(currentClient));
        fileValidator.validate(file);

        DocumentUploadResult<Document> uploadResult = documentService.uploadSingle(file, callbackUrl, currentClient);

        return ResponseEntity.accepted()
                .header("X-Quota-Limit", String.valueOf(currentClient.getMonthlyQuota()))
                .header("X-Quota-Remaining", String.valueOf(uploadResult.remainingQuota()))
                .body(documentMapper.toResponse(uploadResult.upload()));
    }

    @PostMapping(value = "/upload/batch", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<List<DocumentResponse>> uploadBatch(
            @RequestParam("files") List<MultipartFile> files,
            @RequestParam(value = "callbackUrl", required = false) String callbackUrl,
            HttpServletResponse response
    ) {
        ApiClientDto currentClient = getCurrentClient();

        RateLimitHeaders.apply(response, rateLimitingService.checkRateLimit(currentClient));
        files.forEach(fileValidator::validate);

        DocumentUploadResult<List<Document>> uploadResult = documentService.uploadBatch(files, callbackUrl, currentClient);
        List<DocumentResponse> responses = uploadResult.upload().stream()
                .map(documentMapper::toResponse)
                .toList();

        return ResponseEntity.accepted()
                .header("X-Quota-Limit", String.valueOf(currentClient.getMonthlyQuota()))
                .header("X-Quota-Remaining", String.valueOf(uploadResult.remainingQuota()))
                .body(responses);
    }

    @GetMapping
    public ResponseEntity<Page<DocumentResponse>> getAllDocuments(
            @PageableDefault(size = 20, sort = "uploadedAt", direction = Sort.Direction.DESC) Pageable pageable) {
        pageable.getSort().forEach(order -> {
            if (!SORT_FIELDS.contains(order.getProperty())) {
                throw new InvalidParameterException("Cannot sort by '" + order.getProperty() + "'. Sort by one of: "
                        + String.join(", ", SORT_FIELDS) + ".");
            }
        });

        Page<DocumentResponse> responses = documentService.findAllByClient(getCurrentClient(), pageable)
                .map(documentMapper::toResponse);

        return ResponseEntity.ok(responses);
    }

    @GetMapping("/{id}")
    public ResponseEntity<DocumentDetailResponse> getDocumentDetail(@PathVariable UUID id) {

        return documentService.findByIdAndClient(id, getCurrentClient())
                .map(doc -> new DocumentDetailResponse(
                        doc.getId(),
                        doc.getStatus().name(),
                        extractionResultService.findByDocumentId(doc.getId()).orElse(null),
                        extractionResultService.findWarningsByDocumentId(doc.getId())
                ))
                .map(ResponseEntity::ok)
                // Same answer for "does not exist" and "belongs to another client", in the standard error body.
                .orElseThrow(() -> new ResourceNotFoundException("Document", "id", id));
    }

    private ApiClientDto getCurrentClient() {
        return (ApiClientDto) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
    }

    public record DocumentResponse(UUID id, String status) {}

    public record DocumentDetailResponse(UUID id, String status, ExtractedInvoiceData result, List<String> warnings) { }
}

