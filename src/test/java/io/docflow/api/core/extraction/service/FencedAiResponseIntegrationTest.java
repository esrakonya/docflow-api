package io.docflow.api.core.extraction.service;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.extraction.entity.ExtractedData;
import io.docflow.api.core.extraction.repository.ExtractedDataRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

// Models often wrap JSON in a Markdown code fence. The output converter tolerates that,
// but the jsonb column for the raw response does not, so the whole save used to fail.
class FencedAiResponseIntegrationTest extends BaseIntegrationTest {

    private static final String FENCED_AI_RESPONSE = """
            ```json
            {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
             "dueDate":"2026-11-30","currency":"TRY","totalAmount":100.00,"taxAmount":18.00,
             "lineItems":[],"confidence":0.99}
            ```
            """;

    @Autowired
    private DocumentExtractionService extractionService;

    @Autowired
    private ExtractedDataRepository extractedDataRepository;

    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @Test
    @SuppressWarnings("unchecked")
    void fencedAiResponse_isSavedAsPlainJson() {
        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Fence Test Co")
                .plan(getFreePlan())
                .build());

        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PENDING)
                .client(apiClient)
                .build());

        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenReturn(FENCED_AI_RESPONSE);

        extractionService.extractAndSave(
                document.getId(),
                "fake".getBytes(),
                "application/pdf"
        );

        ExtractedData saved = extractedDataRepository.findByDocumentId(document.getId()).orElseThrow();

        assertThat(saved.getRawLlmResponse()).startsWith("{");
    }
}
