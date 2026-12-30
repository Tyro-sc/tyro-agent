package sc.tyro.agent.cli;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import sc.tyro.agent.config.FactoryOptions;
import sc.tyro.agent.dispatch.DispatchResult;
import sc.tyro.agent.model.UiTestPlan;
import sc.tyro.agent.orchestrator.FactoryOrchestrator;
import sc.tyro.agent.orchestrator.FactoryRunResult;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FactoryCliRunnerTest {

    @Test
    void failsFastWithActionableMessageWhenGeminiApiKeyMissing() {
        FactoryOrchestrator orchestrator = mock(FactoryOrchestrator.class);
        var runner = new FactoryCliRunner(orchestrator, "");

        runner.run(new DefaultApplicationArguments("--input=/tmp/in", "--output=/tmp/out"));

        assertThat(runner.getExitCode()).isEqualTo(1);
        verify(orchestrator, never()).run(any());
    }

    @Test
    void delegatesParsedOptionsToOrchestratorAndSetsExitCode() {
        FactoryOrchestrator orchestrator = mock(FactoryOrchestrator.class);
        var plan = new UiTestPlan("Login", "/login", "Auth", List.of(), List.of(), List.of());
        when(orchestrator.run(any(FactoryOptions.class))).thenReturn(new FactoryRunResult(
                plan,
                List.of(Path.of("/tmp/out/src/test/groovy/sc/tyro/generated/LoginPageTest.groovy")),
                List.of(),
                new DispatchResult(true, 0, "ok")
        ));

        var runner = new FactoryCliRunner(orchestrator, "valid-api-key");
        runner.run(new DefaultApplicationArguments("--input=/tmp/in", "--output=/tmp/out"));

        assertThat(runner.getExitCode()).isZero();
        verify(orchestrator).run(any(FactoryOptions.class));
    }

    @Test
    void returnsNonZeroExitCodeWhenDispatchFails() {
        FactoryOrchestrator orchestrator = mock(FactoryOrchestrator.class);
        var plan = new UiTestPlan("Login", "/login", "Auth", List.of(), List.of(), List.of());
        when(orchestrator.run(any(FactoryOptions.class))).thenReturn(new FactoryRunResult(
                plan,
                List.of(),
                List.of(),
                new DispatchResult(false, 2, "agent failed")
        ));

        var runner = new FactoryCliRunner(orchestrator, "valid-api-key");
        runner.run(new DefaultApplicationArguments("--input=/tmp/in", "--output=/tmp/out"));

        assertThat(runner.getExitCode()).isEqualTo(2);
    }
}
