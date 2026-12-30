package sc.tyro.agent.pipeline;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import sc.tyro.agent.knowledge.TyroKnowledgeProvider;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GenerateStageTest {

    @Test
    void includesPackageNameAndRepairViolationsInPromptAndDeserializesSuite() {
        String suiteJson = """
                {
                  "files": [
                    {
                      "relativePath": "LoginPageTest.groovy",
                      "content": "package com.acme.ui\\nimport static sc.tyro.core.Tyro.*\\nclass LoginPageTest {}"
                    }
                  ],
                  "assumptions": ["Base URL is http://localhost:8080"],
                  "verificationChecklist": ["Run mvn test"]
                }
                """;
        AtomicReference<Prompt> captured = new AtomicReference<>();
        ChatModel stubModel = prompt -> {
            captured.set(prompt);
            return new ChatResponse(List.of(new Generation(new AssistantMessage(suiteJson))));
        };

        var stage = new GenerateStage(new TyroKnowledgeProvider(), new ObjectMapper());
        var plan = new UiTestPlan("Login", "/login", "Auth screen", List.of(), List.of(), List.of());

        GeneratedTestSuite suite = stage.generate(
                ChatClient.builder(stubModel).build(),
                plan,
                "Tyro DSL",
                "com.acme.ui",
                List.of("Forbidden Selenium import detected")
        );

        assertThat(suite.files()).hasSize(1);
        assertThat(suite.files().getFirst().relativePath()).isEqualTo("LoginPageTest.groovy");
        assertThat(captured.get().getUserMessage().getText())
                .contains("com.acme.ui")
                .contains("Forbidden Selenium import detected");
    }
}
