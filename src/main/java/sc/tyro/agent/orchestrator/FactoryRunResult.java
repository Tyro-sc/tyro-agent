package sc.tyro.agent.orchestrator;

import sc.tyro.agent.dispatch.DispatchResult;
import sc.tyro.agent.model.UiTestPlan;

import java.nio.file.Path;
import java.util.List;

public record FactoryRunResult(
        UiTestPlan plan,
        List<Path> generatedFiles,
        List<String> guardrailWarnings,
        DispatchResult dispatchResult
) {
}
