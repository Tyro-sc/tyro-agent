package sc.tyro.agent.orchestrator;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import sc.tyro.agent.ai.ChatClientFactory;
import sc.tyro.agent.config.FactoryOptions;
import sc.tyro.agent.dispatch.AgentDispatcher;
import sc.tyro.agent.dispatch.DispatchRequest;
import sc.tyro.agent.dispatch.DispatchResult;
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

import java.nio.file.Path;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class FactoryOrchestrator {

    private final WorkspaceLoader workspaceLoader;
    private final TyroKnowledgeProvider knowledgeProvider;
    private final ChatClientFactory chatClientFactory;
    private final AnalyzeStage analyzeStage;
    private final GenerateStage generateStage;
    private final StaticGuardrail staticGuardrail;
    private final ArtifactWriter artifactWriter;
    private final Map<DispatchMode, AgentDispatcher> dispatchers;

    public FactoryOrchestrator(
            WorkspaceLoader workspaceLoader,
            TyroKnowledgeProvider knowledgeProvider,
            ChatClientFactory chatClientFactory,
            AnalyzeStage analyzeStage,
            GenerateStage generateStage,
            StaticGuardrail staticGuardrail,
            ArtifactWriter artifactWriter,
            List<AgentDispatcher> dispatcherList
    ) {
        this.workspaceLoader = workspaceLoader;
        this.knowledgeProvider = knowledgeProvider;
        this.chatClientFactory = chatClientFactory;
        this.analyzeStage = analyzeStage;
        this.generateStage = generateStage;
        this.staticGuardrail = staticGuardrail;
        this.artifactWriter = artifactWriter;
        this.dispatchers = new EnumMap<>(DispatchMode.class);
        for (AgentDispatcher dispatcher : dispatcherList) {
            this.dispatchers.put(dispatcher.mode(), dispatcher);
        }
    }

    public FactoryRunResult run(FactoryOptions options) {
        WorkspaceInput input = workspaceLoader.load(options.inputDir(), options.bundleDocsDir());
        String tyroKnowledge = knowledgeProvider.buildKnowledgeContext(input.bundleDocs());
        ChatClient client = chatClientFactory.create(options.provider(), options.model());

        UiTestPlan plan = analyzeStage.analyze(client, input, tyroKnowledge);

        if (options.dryRun()) {
            Path planFile = artifactWriter.writePlanOnly(options.outputDir(), plan);
            return new FactoryRunResult(
                    plan,
                    List.of(),
                    List.of(),
                    new DispatchResult(true, 0, "Dry run complete. Plan written to " + planFile)
            );
        }

        GeneratedTestSuite suite = generateStage.generate(client, plan, tyroKnowledge, options.packageName(), List.of());
        List<String> violations = staticGuardrail.validate(suite);
        if (!violations.isEmpty()) {
            suite = generateStage.generate(client, plan, tyroKnowledge, options.packageName(), violations);
            violations = staticGuardrail.validate(suite);
        }

        ArtifactWriter.WrittenArtifacts written = artifactWriter.writeAll(
                options.outputDir(),
                options.packageName(),
                options.overwrite(),
                plan,
                suite,
                violations
        );

        AgentDispatcher dispatcher = dispatchers.get(options.dispatchMode());
        if (dispatcher == null) {
            throw new IllegalStateException("No AgentDispatcher registered for mode: " + options.dispatchMode());
        }

        DispatchResult dispatchResult = dispatcher.dispatch(new DispatchRequest(
                options.outputDir(),
                written.handoffFile(),
                written.manifestFile(),
                written.testFiles(),
                options.dispatchCommand()
        ));

        return new FactoryRunResult(plan, written.testFiles(), violations, dispatchResult);
    }
}
