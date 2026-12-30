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

    @Test
    void resolvesRelativeOutputDirAndHandoffFileWithoutDoublingPaths(@TempDir Path tempDir) throws Exception {
        Path relativeOutput = Path.of("").toAbsolutePath().relativize(tempDir.resolve("rel-proj"));
        Path metaDir = Files.createDirectories(relativeOutput.resolve(".tyro-factory"));
        Path relativeHandoff = metaDir.resolve("handoff.md");
        Path relativeManifest = metaDir.resolve("manifest.json");
        Files.writeString(relativeHandoff, "relative-handoff-ok");
        Files.writeString(relativeManifest, "{}");

        var request = new DispatchRequest(
                relativeOutput,
                relativeHandoff,
                relativeManifest,
                List.of(),
                "cat {{handoffFile}}"
        );

        DispatchResult result = dispatcher.dispatch(request);

        assertThat(result.success()).isTrue();
        assertThat(result.message()).contains("relative-handoff-ok");
    }

    @Test
    void closesStdinAndEnforcesCommandTimeout(@TempDir Path outputDir) {
        var shortTimeoutDispatcher = new CommandAgentDispatcher(java.time.Duration.ofMillis(200));

        // Bare `cat` reads stdin; if stdin is closed it exits 0 immediately instead of hanging
        DispatchResult catResult = shortTimeoutDispatcher.dispatch(new DispatchRequest(
                outputDir, outputDir.resolve("h.md"), outputDir.resolve("m.json"), List.of(), "cat"
        ));
        assertThat(catResult.success()).isTrue();

        DispatchResult timeoutResult = shortTimeoutDispatcher.dispatch(new DispatchRequest(
                outputDir, outputDir.resolve("h.md"), outputDir.resolve("m.json"), List.of(), "sleep 5"
        ));
        assertThat(timeoutResult.success()).isFalse();
        assertThat(timeoutResult.exitCode()).isEqualTo(124);
        assertThat(timeoutResult.message()).contains("timed out");
    }

    @Test
    void exportsPathsAsEnvironmentVariablesSafeForSpecialDirectoryNames(@TempDir Path tempDir) throws Exception {
        Path trickyDir = Files.createDirectories(tempDir.resolve("dir_$(echo_PWNED)"));
        Path handoff = trickyDir.resolve("handoff.md");
        Path manifest = trickyDir.resolve("manifest.json");
        Files.writeString(handoff, "ok");
        Files.writeString(manifest, "{}");

        DispatchResult result = dispatcher.dispatch(new DispatchRequest(
                trickyDir, handoff, manifest, List.of(), "printf '%s' \"$TYRO_HANDOFF_FILE\""
        ));

        assertThat(result.success()).isTrue();
        assertThat(result.message()).isEqualTo(handoff.toAbsolutePath().normalize().toString());
    }

    @Test
    void handlesLargeOutputWithoutPipeDeadlock(@TempDir Path outputDir) {
        var boundedDispatcher = new CommandAgentDispatcher(java.time.Duration.ofSeconds(5));

        DispatchResult result = boundedDispatcher.dispatch(new DispatchRequest(
                outputDir,
                outputDir.resolve("h.md"),
                outputDir.resolve("m.json"),
                List.of(),
                "head -c 262144 /dev/zero | tr '\\0' 'a'"
        ));

        assertThat(result.success()).isTrue();
        assertThat(result.exitCode()).isZero();
        assertThat(result.message().length()).isLessThanOrEqualTo(66_000);
    }

    @Test
    void terminatesChildProcessTreeOnTimeout(@TempDir Path outputDir) throws Exception {
        var shortTimeoutDispatcher = new CommandAgentDispatcher(java.time.Duration.ofMillis(300));
        Path pidFile = outputDir.resolve("child.pid");

        DispatchResult result = shortTimeoutDispatcher.dispatch(new DispatchRequest(
                outputDir,
                outputDir.resolve("h.md"),
                outputDir.resolve("m.json"),
                List.of(),
                "sleep 30 & echo $! > child.pid; wait"
        ));

        assertThat(result.success()).isFalse();
        assertThat(result.exitCode()).isEqualTo(124);
        assertThat(pidFile).exists();
        long childPid = Long.parseLong(Files.readString(pidFile).trim());
        boolean stillAlive = ProcessHandle.of(childPid).map(ProcessHandle::isAlive).orElse(false);
        assertThat(stillAlive).isFalse();
    }
}
