package io.docflow.api.config;

import org.springframework.ai.anthropic.AnthropicChatModel;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

@Configuration
public class AiProviderConfig {

    // An unknown AI_PROVIDER would fail here; StartupSecretsCheck reports it with the rest.
    @Bean
    @DependsOn(StartupSecretsCheck.BEAN_NAME)
    public ChatClient documentChatClient(
            @Value("${docflow.ai.provider:gemini}") String provider,
            AnthropicChatModel anthropicChatModel,
            GoogleGenAiChatModel googleGenAiChatModel
    ) {
        return switch (provider.toLowerCase()) {
            case "anthropic", "claude" -> ChatClient.create(anthropicChatModel);
            case "gemini", "google" -> ChatClient.create(googleGenAiChatModel);
            default -> throw new IllegalArgumentException(
                    "Unknown docflow.ai.provider value: '" + provider
                            + "'. Valid values are: 'anthropic', 'gemini'.");
        };
    }
}
