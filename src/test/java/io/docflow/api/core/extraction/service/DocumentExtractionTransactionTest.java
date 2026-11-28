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

    // Yapay zekâ gerçekte bu formatta bir JSON döndürüyor. Testte gerçek AI'ya gitmeyip bunu kullanıyoruz.
    private static final String FAKE_AI_RESPONSE = """
            {"vendorName":"Test Store","invoiceNumber":"INV-1","invoiceDate":"2026-11-01",
             "dueDate":"2026-11-30","currency":"TRY","totalAmount":100.00,"taxAmount":18.00,
             "lineItems":[],"confidence":0.99}
            """;

    @Autowired
    private DocumentExtractionService extractionService;

    // RETURNS_DEEP_STUBS: ChatClient zincirleme çağrılıyor (prompt().user(...).call().content()).
    // Bu ayar, zincirin her halkasını otomatik taklit eder; böylece sadece son halkayı (content) ayarlarız.
    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    private ChatClient chatClient;

    @Test
    @SuppressWarnings("unchecked")
    void statusShouldBeVisibleAsProcessingWhileWaitingForAi() {
        // TODO 1: Bir ApiClient kaydet (webhookSecret gerekmez).
        //         İpucu: WebhookWorkerIntegrationTest'te nasıl yaptığına bak.
        ApiClient apiClient = apiClientRepository.save(ApiClient.builder()
                .companyName("Transaction Test Co")
                .plan(getFreePlan())
                .build());


        // TODO 2: Bu client'a ait bir Document kaydet. status = PENDING olsun.
        //         callbackUrl bu test için gerekli değil.
        Document document = documentRepository.save(Document.builder()
                .originalFilename("invoice.pdf")
                .storagePath("test/invoice.pdf")
                .status(DocumentStatus.PENDING)
                .client(apiClient)
                .build());


        // "Dışarıdan bakan kişi" ne gördü? Onu buraya not edeceğiz.
        AtomicReference<DocumentStatus> statusSeenFromOutside = new AtomicReference<>();

        // Yapay zekâya soru sorulduğu AN (yani 30 saniyelik beklemenin tam ortası) bu blok çalışır.
        when(chatClient.prompt().user(any(Consumer.class)).call().content()).thenAnswer(invocation -> {

            // CompletableFuture.supplyAsync = "bu işi BAŞKA bir thread'de yap".
            // Başka thread = başka bir kişi = extractAndSave'in transaction'ının DIŞINDA biri.
            // .get() = o kişi işini bitirene kadar bekle ve sonucu al.
            DocumentStatus seen = CompletableFuture.supplyAsync(() ->
                    // TODO 3: Belgeyi veritabanından id'siyle bul ve status'unu döndür.
                    //         İpucu: documentRepository.findById(...) bir Optional döner.
                    documentRepository.findById(document.getId()).orElseThrow().getStatus()
            ).get();

            statusSeenFromOutside.set(seen);
            return FAKE_AI_RESPONSE;
        });

        // TODO 4: extractionService.extractAndSave(...) metodunu çağır.
        //         Dosya içeriği için "fake".getBytes(), mimeType için "application/pdf" kullanabilirsin.
        extractionService.extractAndSave(
                document.getId(),
                "fake".getBytes(),
                "application/pdf"

        );


        // TODO 5: statusSeenFromOutside içindeki değerin PROCESSING olduğunu doğrula.
        //         İpucu: assertThat(...).isEqualTo(...)
        assertThat(statusSeenFromOutside.get()).isEqualTo(DocumentStatus.PROCESSING);

    }
}
