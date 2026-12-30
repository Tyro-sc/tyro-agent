package sc.tyro.agent.dispatch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CommandAgentDispatcherTest {

    private final CommandAgentDispatcher dispatcher = new CommandAgentDispatcher();

    @Test
    void executesCommandTemplateWithPlaceholdersInOutputDir(@TempDir Path outputDir) throws Exception {
        Path handoff = outputDir.resolve("handoff.md");
        Path manifest = outputDir.resolve("manifest.json");
        Files.writeString(handoff, "hello-tyro-handoff");
        Files.writeString(manifest, "{}");

        var request = new DispatchRequest(
                outputDir,
                handoff,
                manifest,
                List.of(),
                "cat {{handoffFile}}"
        );

        DispatchResult result = dispatcher.dispatch(request);

        assertThat(result.success()).isTrue();
        assertThat(result.exitCode()).isZero();
        assertThat(result.message()).contains("hello-tyro-handoff");
    }

    @Test
    void returnsFailureResultOnNonZeroExitCode(@TempDir Path outputDir) {
        var request = new DispatchRequest(
                outputDir,
                outputDir.resolve("handoff.md"),
                outputDir.resolve("manifest.json"),
                List.of(),
                "exit 42"
        );

        DispatchResult result = dispatcher.dispatch(request);

        assertThat(result.success()).isFalse();
        assertThat(result.exitCode()).isEqualTo(42);
    }
}
