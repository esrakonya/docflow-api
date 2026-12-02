package io.docflow.api.core.extraction.service;

import io.docflow.api.BaseIntegrationTest;
import io.docflow.api.core.client.entity.ApiClient;
import io.docflow.api.core.document.entity.Document;
import io.docflow.api.core.document.entity.DocumentStatus;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

class DocumentExtractionTransactionTest extends BaseIntegrationTest {

    // The AI returns JSON in this shape. The test uses it instead of calling a real model.
    private static final String FAKE_AI_RESPONSE = """
            {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
             "dueDate":"2026-11-30","currency":"TRY","totalAmount":100.00,"taxAmount":18.00,
             "lineItems":[],"confidence":0.99}
            """;

    @Autowired
    private DocumentExtractionService extractionService;

    // RETURNS_DEEP_STUBS: ChatClient is called as a chain (prompt().user(...).call().content()).
    // Every link of the chain is mocked automatically, so only the last one (content) needs stubbing.
    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @Test
    @SuppressWarnings("unchecked")
    void statusShouldBeVisibleAsProcessingWhileWaitingForAi() {
        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Transaction Test Co")
                .plan(getFreePlan())
                .build());

        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PENDING)
                .client(apiClient)
                .build());

        // What an observer outside the extraction transaction saw.
        AtomicReference<DocumentStatus> statusSeenFromOutside = new AtomicReference<>();

        // Runs at the moment the AI is called, i.e. in the middle of the slow model call.
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenAnswer(invocation -> {

            // supplyAsync runs the read on another thread, i.e. outside extractAndSave's transaction.
            // .get() waits for that read to finish.
            DocumentStatus seen = CompletableFuture.supplyAsync(() ->
                    documentRepository.findById(document.getId()).orElseThrow().getStatus()
            ).get();

            statusSeenFromOutside.set(seen);
            return FAKE_AI_RESPONSE;
        });

        extractionService.extractAndSave(
                document.getId(),
                "fake".getBytes(),
                "application/pdf"
        );

        // PROCESSING must already be committed before the slow AI call starts.
        assertThat(statusSeenFromOutside.get()).isEqualTo(DocumentStatus.PROCESSING);
    }
}
