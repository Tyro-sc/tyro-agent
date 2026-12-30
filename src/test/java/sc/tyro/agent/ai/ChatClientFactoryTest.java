package sc.tyro.agent.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatClientFactoryTest {

    @Test
    void resolvesRegisteredProviderAndAppliesModelOverride() {
        AtomicReference<Prompt> captured = new AtomicReference<>();
        ChatModel stubModel = prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        };

        var factory = new ChatClientFactory(Map.of("google-genai", stubModel));
        ChatClient client = factory.create("google-genai", "gemini-2.5-pro");

        String reply = client.prompt().user("hello").call().content();

        assertThat(reply).isEqualTo("ok");
        assertThat(captured.get().getOptions()).isNotNull();
        assertThat(captured.get().getOptions().getModel()).isEqualTo("gemini-2.5-pro");
    }

    @Test
    void failsWithSupportedProvidersWhenUnknownProviderRequested() {
        ChatModel stubModel = prompt -> new ChatResponse(List.of(new Generation(new AssistantMessage("ok"))));
        var factory = new ChatClientFactory(Map.of("google-genai", stubModel));

        assertThatThrownBy(() -> factory.create("unknown-llm", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("unknown-llm")
                .hasMessageContaining("google-genai");
    }
}
