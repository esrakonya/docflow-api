package io.docflow.api.core.document.controller;

import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.document.repository.DocumentRepository;
import io.docflow.api.core.document.service.CorrectionService;
import io.docflow.api.core.extraction.dto.ExtractionCorrectionRequest;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.util.UUID;

@Controller
@RequestMapping("/admin/dashboard")
@RequiredArgsConstructor
public class AdminViewController {

    private final DocumentRepository documentRepository;
    private final ExtractedDataRepository extractedDataRepository;
    private final CorrectionService correctionService;

    @GetMapping
    public String showDashboard(
            Model model,
            @PageableDefault(size = 10, sort = "uploadedAt", direction = Sort.Direction.DESC) Pageable pageable,
            @RequestParam(required = false) DocumentStatus status
    ) {
        Page<Document> documentPage = (status == null)
                ? documentRepository.findAll(pageable)
                : documentRepository.findAllByStatus(status, pageable);

        model.addAttribute("documents", documentPage.getContent());
        model.addAttribute("currentPage", documentPage.getNumber());
        model.addAttribute("totalPages", documentPage.getTotalPages());
        model.addAttribute("totalItems", documentPage.getTotalElements());
        model.addAttribute("selectedStatus", status);

        return "dashboard";
    }

    @GetMapping("/document/{id}")
    public String showDocumentDetail(@PathVariable UUID id, Model model) {
        extractedDataRepository.findByDocumentIdWithItems(id).ifPresentOrElse(
                data -> {
                    model.addAttribute("data", data);
                    model.addAttribute("correction", new ExtractionCorrectionRequest(
                            data.getVendorName(),
                            data.getInvoiceNumber(),
                            data.getInvoiceDate(),
                            data.getTotalAmount(),
                            data.getTaxAmount(),
                            data.getCurrency()));
                },
                () -> model.addAttribute("error", "AI data not available for this document.")
        );
        return "document-detail";
    }

    @PostMapping("/document/{id}/correction")
    public String submitCorrection(@PathVariable UUID id,
                                   @Valid @ModelAttribute("correction") ExtractionCorrectionRequest correction,
                                   BindingResult bindingResult,
                                   Model model,
                                   RedirectAttributes redirectAttributes) {
        if (bindingResult.hasErrors()) {
            extractedDataRepository.findByDocumentIdWithItems(id)
                    .ifPresent(data -> model.addAttribute("data", data));
            model.addAttribute("formError", "Vendor name, invoice number, invoice date and total amount are required.");
            return "document-detail";
        }

        correctionService.correctData(id, correction);
        redirectAttributes.addFlashAttribute("success", "Correction saved.");
        return "redirect:/admin/dashboard/document/" + id;
    }
}
