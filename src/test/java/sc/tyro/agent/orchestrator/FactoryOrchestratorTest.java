package sc.tyro.agent.orchestrator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.chat.client.ChatClient;
import sc.tyro.agent.ai.ChatClientFactory;
import sc.tyro.agent.config.FactoryOptions;
import sc.tyro.agent.dispatch.DispatchResult;
import sc.tyro.agent.dispatch.FileHandoffDispatcher;
import sc.tyro.agent.knowledge.TyroKnowledgeProvider;
import sc.tyro.agent.model.DispatchMode;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import sc.tyro.agent.output.ArtifactWriter;
import sc.tyro.agent.pipeline.AnalyzeStage;
import sc.tyro.agent.pipeline.GenerateStage;
import sc.tyro.agent.pipeline.StaticGuardrail;
import sc.tyro.agent.workspace.WorkspaceInput;
import sc.tyro.agent.workspace.WorkspaceLoader;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FactoryOrchestratorTest {

    private final UiTestPlan samplePlan = new UiTestPlan(
            "Login", "/login", "Auth screen", List.of(), List.of(), List.of()
    );

    private final GeneratedTestSuite cleanSuite = new GeneratedTestSuite(
            List.of(new GeneratedTestSuite.GeneratedFile(
                    "LoginPageTest.groovy",
                    "package sc.tyro.generated\nimport static sc.tyro.core.Tyro.*\nclass LoginPageTest {}"
            )),
            List.of(),
            List.of()
    );

    private final GeneratedTestSuite badSuite = new GeneratedTestSuite(
            List.of(new GeneratedTestSuite.GeneratedFile(
                    "LoginPageTest.groovy",
                    "package sc.tyro.generated\nimport org.openqa.selenium.By\nclass LoginPageTest {}"
            )),
            List.of(),
            List.of()
    );

    private Path createSampleInput(Path root) throws Exception {
        Path input = Files.createDirectories(root.resolve("input"));
        Path stories = Files.createDirectories(input.resolve("stories"));
        Files.writeString(stories.resolve("login.md"), "As a user I want to log in");
        return input;
    }

    @Test
    void runsFullPipelineAndDispatchesOnCleanGeneration(@TempDir Path tempDir) throws Exception {
        Path input = createSampleInput(tempDir);
        Path output = tempDir.resolve("output");

        ChatClientFactory clientFactory = mock(ChatClientFactory.class);
        ChatClient client = mock(ChatClient.class);
        AnalyzeStage analyzeStage = mock(AnalyzeStage.class);
        GenerateStage generateStage = mock(GenerateStage.class);

        when(clientFactory.create("google-genai", null)).thenReturn(client);
        when(analyzeStage.analyze(eq(client), any(WorkspaceInput.class), any())).thenReturn(samplePlan);
        when(generateStage.generate(eq(client), eq(samplePlan), any(), eq("sc.tyro.generated"), eq(List.of())))
                .thenReturn(cleanSuite);

        var orchestrator = new FactoryOrchestrator(
                new WorkspaceLoader(),
                new TyroKnowledgeProvider(),
                clientFactory,
                analyzeStage,
                generateStage,
                new StaticGuardrail(),
                new ArtifactWriter(new ObjectMapper()),
                List.of(new FileHandoffDispatcher())
        );

        var options = new FactoryOptions(input, output, "sc.tyro.generated", false, DispatchMode.FILE, null, "google-genai", null, false, null);
        FactoryRunResult result = orchestrator.run(options);

        assertThat(result.guardrailWarnings()).isEmpty();
        assertThat(result.generatedFiles()).hasSize(1);
        assertThat(result.dispatchResult()).extracting(DispatchResult::success).isEqualTo(true);
        verify(generateStage, times(1)).generate(any(), any(), any(), any(), any());
    }

    @Test
    void retriesGenerationOnceWhenGuardrailFindsViolations(@TempDir Path tempDir) throws Exception {
        Path input = createSampleInput(tempDir);
        Path output = tempDir.resolve("output");

        ChatClientFactory clientFactory = mock(ChatClientFactory.class);
        ChatClient client = mock(ChatClient.class);
        AnalyzeStage analyzeStage = mock(AnalyzeStage.class);
        GenerateStage generateStage = mock(GenerateStage.class);

        when(clientFactory.create("google-genai", null)).thenReturn(client);
        when(analyzeStage.analyze(eq(client), any(), any())).thenReturn(samplePlan);
        when(generateStage.generate(eq(client), eq(samplePlan), any(), eq("sc.tyro.generated"), eq(List.of())))
                .thenReturn(badSuite);
        when(generateStage.generate(eq(client), eq(samplePlan), any(), eq("sc.tyro.generated"), org.mockito.ArgumentMatchers.argThat(l -> !l.isEmpty())))
                .thenReturn(cleanSuite);

        var orchestrator = new FactoryOrchestrator(
                new WorkspaceLoader(),
                new TyroKnowledgeProvider(),
                clientFactory,
                analyzeStage,
                generateStage,
                new StaticGuardrail(),
                new ArtifactWriter(new ObjectMapper()),
                List.of(new FileHandoffDispatcher())
        );

        var options = new FactoryOptions(input, output, "sc.tyro.generated", false, DispatchMode.FILE, null, "google-genai", null, false, null);
        FactoryRunResult result = orchestrator.run(options);

        assertThat(result.guardrailWarnings()).isEmpty();
        verify(generateStage, times(2)).generate(any(), any(), any(), any(), any());
    }

    @Test
    void recordsWarningsWhenGuardrailViolationsPersistAfterRetry(@TempDir Path tempDir) throws Exception {
        Path input = createSampleInput(tempDir);
        Path output = tempDir.resolve("output");

        ChatClientFactory clientFactory = mock(ChatClientFactory.class);
        ChatClient client = mock(ChatClient.class);
        AnalyzeStage analyzeStage = mock(AnalyzeStage.class);
        GenerateStage generateStage = mock(GenerateStage.class);

        when(clientFactory.create("google-genai", null)).thenReturn(client);
        when(analyzeStage.analyze(eq(client), any(), any())).thenReturn(samplePlan);
        when(generateStage.generate(any(), any(), any(), any(), any())).thenReturn(badSuite);

        var orchestrator = new FactoryOrchestrator(
                new WorkspaceLoader(),
                new TyroKnowledgeProvider(),
                clientFactory,
                analyzeStage,
                generateStage,
                new StaticGuardrail(),
                new ArtifactWriter(new ObjectMapper()),
                List.of(new FileHandoffDispatcher())
        );

        var options = new FactoryOptions(input, output, "sc.tyro.generated", false, DispatchMode.FILE, null, "google-genai", null, false, null);
        FactoryRunResult result = orchestrator.run(options);

        assertThat(result.guardrailWarnings()).isNotEmpty();
        verify(generateStage, times(2)).generate(any(), any(), any(), any(), any());
        assertThat(Files.readString(output.resolve(".tyro-factory/handoff.md"))).contains("Static Guardrail Warnings");
    }

    @Test
    void dryRunStopsAfterAnalyzeStageAndWritesPlanOnly(@TempDir Path tempDir) throws Exception {
        Path input = createSampleInput(tempDir);
        Path output = tempDir.resolve("output");

        ChatClientFactory clientFactory = mock(ChatClientFactory.class);
        ChatClient client = mock(ChatClient.class);
        AnalyzeStage analyzeStage = mock(AnalyzeStage.class);
        GenerateStage generateStage = mock(GenerateStage.class);

        when(clientFactory.create("google-genai", null)).thenReturn(client);
        when(analyzeStage.analyze(eq(client), any(), any())).thenReturn(samplePlan);

        var orchestrator = new FactoryOrchestrator(
                new WorkspaceLoader(),
                new TyroKnowledgeProvider(),
                clientFactory,
                analyzeStage,
                generateStage,
                new StaticGuardrail(),
                new ArtifactWriter(new ObjectMapper()),
                List.of(new FileHandoffDispatcher())
        );

        var options = new FactoryOptions(input, output, "sc.tyro.generated", false, DispatchMode.FILE, null, "google-genai", null, true, null);
        FactoryRunResult result = orchestrator.run(options);

        assertThat(result.generatedFiles()).isEmpty();
        assertThat(output.resolve(".tyro-factory/test-plan.json")).exists();
        verify(generateStage, never()).generate(any(), any(), any(), any(), any());
    }
}
