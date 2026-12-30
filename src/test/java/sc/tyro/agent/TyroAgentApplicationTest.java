package sc.tyro.agent;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "factory.cli.enabled=false",
        "spring.ai.google.genai.api-key=test-key"
})
class TyroAgentApplicationTest {

    @MockitoBean
    ChatModel chatModel;

    @Test
    void contextLoads() {
        assertThat(chatModel).isNotNull();
    }
}
