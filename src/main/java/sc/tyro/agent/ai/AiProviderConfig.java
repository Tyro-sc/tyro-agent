package sc.tyro.agent.ai;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class AiProviderConfig {

    @Bean
    public ChatClientFactory chatClientFactory(
            ObjectProvider<ChatModel> chatModelProvider,
            @Value("${spring.ai.google.genai.api-key:}") String geminiApiKey
    ) {
        return ChatClientFactory.fromSuppliers(Map.of("google-genai", () -> {
            if (geminiApiKey == null || geminiApiKey.isBlank()) {
                throw new IllegalStateException(
                        "GEMINI_API_KEY (or spring.ai.google.genai.api-key) is required for provider 'google-genai'.");
            }
            return chatModelProvider.getObject();
        }));
    }
}
