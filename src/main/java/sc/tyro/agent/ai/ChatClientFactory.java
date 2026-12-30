package sc.tyro.agent.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

import java.util.Map;
import java.util.TreeSet;

public class ChatClientFactory {

    private final Map<String, ChatModel> providers;

    public ChatClientFactory(Map<String, ChatModel> providers) {
        this.providers = Map.copyOf(providers);
    }

    public ChatClient create(String provider, String modelOverride) {
        ChatModel chatModel = providers.get(provider);
        if (chatModel == null) {
            throw new IllegalArgumentException(
                    "Unknown AI provider '" + provider + "'. Supported providers: " + new TreeSet<>(providers.keySet()));
        }
        ChatClient.Builder builder = ChatClient.builder(chatModel);
        if (modelOverride != null && !modelOverride.isBlank()) {
            builder.defaultOptions(ChatOptions.builder().model(modelOverride));
        }
        return builder.build();
    }
}
