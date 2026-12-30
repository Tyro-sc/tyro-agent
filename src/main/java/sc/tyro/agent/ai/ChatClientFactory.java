package sc.tyro.agent.ai;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Supplier;

public class ChatClientFactory {

    private final Map<String, Supplier<ChatModel>> providers;

    public ChatClientFactory(Map<String, ChatModel> providers) {
        Map<String, Supplier<ChatModel>> map = new LinkedHashMap<>();
        providers.forEach((key, model) -> map.put(key, () -> model));
        this.providers = Map.copyOf(map);
    }

    public static ChatClientFactory fromSuppliers(Map<String, Supplier<ChatModel>> providers) {
        return new ChatClientFactory(providers, true);
    }

    private ChatClientFactory(Map<String, Supplier<ChatModel>> providers, boolean ignored) {
        this.providers = Map.copyOf(providers);
    }

    public ChatClient create(String provider, String modelOverride) {
        Supplier<ChatModel> supplier = providers.get(provider);
        if (supplier == null) {
            throw new IllegalArgumentException(
                    "Unknown AI provider '" + provider + "'. Supported providers: " + new TreeSet<>(providers.keySet()));
        }
        ChatClient.Builder builder = ChatClient.builder(supplier.get());
        if (modelOverride != null && !modelOverride.isBlank()) {
            builder.defaultOptions(ChatOptions.builder().model(modelOverride));
        }
        return builder.build();
    }
}
