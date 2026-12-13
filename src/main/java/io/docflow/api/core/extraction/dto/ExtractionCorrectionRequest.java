package io.docflow.api.core.extraction.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.format.annotation.DateTimeFormat;

import java.math.BigDecimal;
import java.time.LocalDate;

public record ExtractionCorrectionRequest(
        @NotBlank String vendorName,
        @NotBlank String invoiceNumber,
        @NotNull @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate invoiceDate,
        @NotNull BigDecimal totalAmount,
        BigDecimal taxAmount,
        String currency
) { }
