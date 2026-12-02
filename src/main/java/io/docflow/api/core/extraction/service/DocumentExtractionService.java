package io.docflow.api.core.extraction.service;

import io.docflow.api.core.document.entity.DocumentStatus;
import io.docflow.api.core.document.service.DocumentService;
import io.docflow.api.core.extraction.dto.ExtractedInvoiceData;
import io.docflow.api.infrastructure.exception.StorageException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.content.Media;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

@Service
@Slf4j
@RequiredArgsConstructor
public class DocumentExtractionService {

    private final ChatClient chatClient;
    private final DocumentService documentService;
    private final ExtractionPersistenceService extractionPersistenceService;

    @Value("classpath:prompts/invoice-extraction.st")
    private Resource promptTemplateResource;

    private final BeanOutputConverter<ExtractedInvoiceData> outputConverter =
            new BeanOutputConverter<>(ExtractedInvoiceData.class);

    public ExtractedInvoiceData extractAndSave(UUID documentId, byte[] fileBytes, String mimeType) {
        documentService.updateStatus(documentId, DocumentStatus.PROCESSING);

        try {
            Media media = new Media(MimeType.valueOf(mimeType), new ByteArrayResource(fileBytes));

            String promptText = promptTemplateResource.getContentAsString(StandardCharsets.UTF_8);

            PromptTemplate promptTemplate = PromptTemplate.builder()
                    .template(promptText)
                    .variables(Map.of("format", outputConverter.getFormat()))
                    .build();

            String rawResponse = chatClient.prompt()
                    .user(spec -> spec.text(promptTemplate.render()).media(media))
                    .call()
                    .content();
            String cleanResponse = stripCodeFence(rawResponse);


            ExtractedInvoiceData dto = outputConverter.convert(cleanResponse);
            extractionPersistenceService.save(documentId, dto, cleanResponse);
            return dto;
        } catch (IOException e) {
            throw new StorageException("Could not read prompt template file!", e);
        }
    }

    private static String stripCodeFence(String response) {
        String trimmed = response.strip();
        if (!trimmed.startsWith("```")) {
            return trimmed;
        }
        int firstNewline = trimmed.indexOf('\n');
        int closingFence = trimmed.lastIndexOf("```");
        return trimmed.substring(firstNewline + 1, closingFence).strip();
    }
}