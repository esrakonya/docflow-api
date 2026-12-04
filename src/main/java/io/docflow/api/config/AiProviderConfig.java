package io.docflow.api.config;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.model.anthropic.autoconfigure.AnthropicConnectionProperties;
import org.springframework.ai.model.google.genai.autoconfigure.chat.GoogleGenAiConnectionProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AiProviderConfig {

    @Bean
    public ChatClient documentChatClient(
            @Value("${docflow.ai.provider:gemini}") String provider,
            AnthropicChatModel anthropicChatModel,
            GoogleGenAiChatModel googleGenAiChatModel,
            AnthropicConnectionProperties anthropicProperties,
            GoogleGenAiConnectionProperties geminiProperties
    ) {
        AiApiKeyValidator.validate(provider, anthropicProperties.getApiKey(), geminiProperties.getApiKey());
        return switch (provider.toLowerCase()) {
            case "anthropic", "claude" -> ChatClient.create(anthropicChatModel);
            case "gemini", "google" -> ChatClient.create(googleGenAiChatModel);
            default -> throw new IllegalArgumentException(
                    "Unknown docflow.ai.provider value: '" + provider
                            + "'. Valid values are: 'anthropic', 'gemini'.");
        };
    }
}
