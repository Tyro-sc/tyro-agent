package sc.tyro.agent.ai;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.ObjectProvider;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class AiProviderConfigTest {

    @Test
    @SuppressWarnings("unchecked")
    void failsFastInServiceLayerWhenGeminiApiKeyIsBlank() {
        ObjectProvider<ChatModel> provider = mock(ObjectProvider.class);
        ChatClientFactory factory = new AiProviderConfig().chatClientFactory(provider, "");

        assertThatThrownBy(() -> factory.create("google-genai", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("GEMINI_API_KEY");

        verify(provider, never()).getObject();
    }
}
