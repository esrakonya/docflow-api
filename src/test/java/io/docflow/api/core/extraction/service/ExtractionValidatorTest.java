package io.docflow.api.core.extraction.service;

import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.core.extraction.validator.ExtractionValidator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the AI Data Validation logic.
 * Ensures the consistency of LLM-extracted invoice data, checking for
 * mathematical accuracy (sum of items vs total) and confidence score thresholds.
 */
public class ExtractionValidatorTest {
    private final ExtractionValidator validator = new ExtractionValidator();

    @Test
    @DisplayName("Should return valid when all extracted data is consistent")
    void shouldReturnValidWhenEverythingMatches() {
        var data = new ExtractedInvoiceData(
                "Global Office Supplies",
                "INV-001",
                LocalDate.now(),
                LocalDate.now(),
                "USD",
                new BigDecimal("100.00"),
                new BigDecimal("18.00"),
                List.of(new ExtractedInvoiceData.LineItem("Office Pen", BigDecimal.ONE, new BigDecimal("82.00"), new BigDecimal("82.00"))),
                new BigDecimal("0.95")
        );

        var result = validator.validate(data);
        assertTrue(result.isValid(), "Validation should pass for consistent invoice data.");
    }

    @Test
    @DisplayName("Should return warning when confidence score is below threshold")
    void shouldReturnWarningWhenConfidenceIsLow() {
        var data = new ExtractedInvoiceData(
                "Global Office Supplies",
                "INV-001",
                LocalDate.now(),
                LocalDate.now(),
                "USD",
                new BigDecimal("100.00"),
                BigDecimal.ZERO,
                List.of(),
                new BigDecimal("0.50")
        );

        var result = validator.validate(data);
        assertFalse(result.isValid());
        assertTrue(result.warnings().get(0).contains("Low confidence score"));
    }

    @Test
    @DisplayName("Should say plainly when the total does not match the line items plus tax")
    void shouldReturnWarningWhenMathMismatch() {
        var data = new ExtractedInvoiceData(
                "Market",
                "123",
                LocalDate.now(),
                LocalDate.now(),
                "USD",
                new BigDecimal("150.00"),
                BigDecimal.ZERO,
                List.of(new ExtractedInvoiceData.LineItem(
                        "Milk",
                        BigDecimal.ONE,
                        new BigDecimal("50.00"),
                        new BigDecimal("50.00")
                )),
                new BigDecimal("0.99")
        );

        var result = validator.validate(data);
        assertFalse(result.isValid());
        assertEquals(List.of("Total does not match the line items plus tax: invoice says 150.00, calculated 50.00."), result.warnings());
    }

    @Test
    @DisplayName("Missing confidence should produce a warning, not an exception")
    void missingConfidence_producesWarning() {
        var data = new ExtractedInvoiceData(
                "Market", "123", LocalDate.now(), LocalDate.now(), "USD",
                new BigDecimal("50.00"), BigDecimal.ZERO,
                List.of(new ExtractedInvoiceData.LineItem("Milk", BigDecimal.ONE,
                        new BigDecimal("50.00"), new BigDecimal("50.00"))),
                null
        );

        var result = validator.validate(data);

        assertFalse(result.isValid());
        assertTrue(result.warnings().contains("Confidence score not provided."));
    }

    @Test
    @DisplayName("Missing line items should produce a warning, not an exception")
    void missingLineItems_producesWarning() {
        var data = new ExtractedInvoiceData(
                "Market",
                "123",
                LocalDate.now(),
                LocalDate.now(),
                "USD",
                new BigDecimal("50.00"),
                BigDecimal.ZERO,
                null,
                new BigDecimal("0.99")
        );

        var result = validator.validate(data);

        assertFalse(result.isValid());
        assertTrue(result.warnings().contains("Line item totals could not be detected."));

    }

    @Test
    @DisplayName("A line item without lineTotal should produce a warning, not an exception")
    void missingLineTotal_producesWarning() {
        var data = new ExtractedInvoiceData(
                "Market", "123", LocalDate.now(), LocalDate.now(), "USD",
                new BigDecimal("50.00"), BigDecimal.ZERO,
                List.of(new ExtractedInvoiceData.LineItem("Milk", BigDecimal.ONE,
                        new BigDecimal("50.00"), null)),
                new BigDecimal("0.99")
        );

        var result = validator.validate(data);

        assertFalse(result.isValid());
        assertTrue(result.warnings().contains("Line item totals could not be detected."));
        assertFalse(result.warnings().stream().anyMatch(w -> w.startsWith("Total does not match")));
    }
}
