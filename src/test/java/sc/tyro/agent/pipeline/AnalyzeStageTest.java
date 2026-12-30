package sc.tyro.agent.pipeline;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.util.MimeTypeUtils;
import sc.tyro.agent.knowledge.TyroKnowledgeProvider;
import sc.tyro.agent.model.UiTestPlan;
import sc.tyro.agent.workspace.WorkspaceInput;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class AnalyzeStageTest {

    @Test
    void sendsMultimodalWireframesAndDeserializesUiTestPlan() {
        String planJson = """
                {
                  "featureName": "Login",
                  "routeHint": "/login",
                  "summary": "User authentication form",
                  "components": [
                    {"name": "email", "tyroType": "Field", "labelOrText": "Email", "purpose": "User email input"}
                  ],
                  "scenarios": [
                    {"name": "Valid login", "category": "happy-path", "steps": ["Fill email"], "assertions": ["Email visible"]}
                  ],
                  "openQuestions": ["What is the redirect URL after login?"]
                }
                """;
        AtomicReference<Prompt> captured = new AtomicReference<>();
        ChatModel stubModel = prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(planJson))));
        };

        var stage = new AnalyzeStage(new TyroKnowledgeProvider());
        var input = new WorkspaceInput(
                List.of(new WorkspaceInput.TextDocument("login.md", "As a user I want to log in")),
                List.of(new WorkspaceInput.TextDocument("rules.md", "Email is required")),
                List.of(new WorkspaceInput.WireframeImage("login.png", new byte[]{1, 2, 3}, MimeTypeUtils.IMAGE_PNG)),
                List.of()
        );

        UiTestPlan plan = stage.analyze(ChatClient.builder(stubModel).build(), input, "Tyro DSL");

        assertThat(plan.featureName()).isEqualTo("Login");
        assertThat(plan.components()).hasSize(1);
        assertThat(plan.scenarios()).hasSize(1);
        assertThat(plan.openQuestions()).containsExactly("What is the redirect URL after login?");

        UserMessage userMessage = captured.get().getUserMessage();
        assertThat(userMessage.getText()).contains("As a user I want to log in").contains("Email is required");
        assertThat(userMessage.getMedia()).hasSize(1);
        assertThat(userMessage.getMedia().getFirst().getMimeType()).isEqualTo(MimeTypeUtils.IMAGE_PNG);
    }
}
