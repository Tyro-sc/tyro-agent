package sc.tyro.agent.ai;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;

@Configuration
public class AiProviderConfig {

    @Bean
    public ChatClientFactory chatClientFactory(ObjectProvider<ChatModel> chatModelProvider) {
        return ChatClientFactory.fromSuppliers(Map.of("google-genai", chatModelProvider::getObject));
    }
}
