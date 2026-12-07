package io.docflow.api.web.admin;

import io.docflow.api.core.document.service.CorrectionService;
import io.docflow.api.core.extraction.dto.ExtractionCorrectionRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@Slf4j
@RestController
@SecurityRequirement(name = "BearerAuth")
@RequestMapping("/api/v1/admin/documents")
@RequiredArgsConstructor
public class ExtractionCorrectionController {

    private final CorrectionService correctionService;

    @PutMapping("/{documentId}/correction")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> correctExtraction(
            @PathVariable UUID documentId,
            @Valid @RequestBody ExtractionCorrectionRequest request
    ) {
        log.info("Admin correction request received for document: {}", documentId);

        correctionService.correctData(documentId, request);

        log.info("Document {} successfully corrected by admin.", documentId);

        return ResponseEntity.noContent().build();
    }
}
