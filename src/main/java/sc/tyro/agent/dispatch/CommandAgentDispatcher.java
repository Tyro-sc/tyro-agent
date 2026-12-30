package sc.tyro.agent.dispatch;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import sc.tyro.agent.model.DispatchMode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class CommandAgentDispatcher implements AgentDispatcher {

    private static final long DEFAULT_TIMEOUT_SECONDS = 900;
    private static final int MAX_OUTPUT_BYTES = 64 * 1024;

    private final Duration timeout;

    public CommandAgentDispatcher() {
        this(Duration.ofSeconds(DEFAULT_TIMEOUT_SECONDS));
    }

    @Autowired
    public CommandAgentDispatcher(
            @Value("${factory.dispatch.command-timeout-seconds:" + DEFAULT_TIMEOUT_SECONDS + "}") long timeoutSeconds
    ) {
        this(Duration.ofSeconds(timeoutSeconds));
    }

    public CommandAgentDispatcher(Duration timeout) {
        this.timeout = timeout;
    }

    @Override
    public DispatchMode mode() {
        return DispatchMode.COMMAND;
    }

    @Override
    public DispatchResult dispatch(DispatchRequest request) {
        if (request.commandTemplate() == null || request.commandTemplate().isBlank()) {
            throw new IllegalArgumentException("Command template is required for command dispatch.");
        }
        Path outputDir = request.outputDir().toAbsolutePath().normalize();
        Path handoffFile = request.handoffFile().toAbsolutePath().normalize();
        Path manifestFile = request.manifestFile().toAbsolutePath().normalize();

        String resolvedCommand = request.commandTemplate()
                .replace("{{handoffFile}}", shellQuote(handoffFile.toString()))
                .replace("{{outputDir}}", shellQuote(outputDir.toString()))
                .replace("{{manifestFile}}", shellQuote(manifestFile.toString()));

        Path outputLog = null;
        Process process = null;
        try {
            outputLog = Files.createTempFile("tyro-dispatch-", ".log");
            ProcessBuilder builder = new ProcessBuilder("sh", "-c", resolvedCommand)
                    .directory(outputDir.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(outputLog.toFile());
            builder.environment().put("TYRO_HANDOFF_FILE", handoffFile.toString());
            builder.environment().put("TYRO_OUTPUT_DIR", outputDir.toString());
            builder.environment().put("TYRO_MANIFEST_FILE", manifestFile.toString());

            process = builder.start();
            process.getOutputStream().close();

            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                destroyProcessTree(process);
                return new DispatchResult(false, 124, "Dispatch command timed out after " + timeout);
            }
            String output = readBoundedOutput(outputLog);
            int exitCode = process.exitValue();
            return new DispatchResult(exitCode == 0, exitCode, output.trim());
        } catch (InterruptedException e) {
            if (process != null) {
                destroyProcessTree(process);
            }
            Thread.currentThread().interrupt();
            return new DispatchResult(false, 1, "Dispatch command interrupted: " + e.getMessage());
        } catch (IOException e) {
            return new DispatchResult(false, 1, "Failed to run dispatch command: " + e.getMessage());
        } finally {
            if (outputLog != null) {
                try {
                    Files.deleteIfExists(outputLog);
                } catch (IOException ignored) {
                    // Best-effort cleanup of temp log file
                }
            }
        }
    }

    private void destroyProcessTree(Process process) {
        List<ProcessHandle> descendants = process.descendants().toList();
        for (ProcessHandle descendant : descendants) {
            descendant.destroyForcibly();
        }
        process.destroyForcibly();
        for (ProcessHandle descendant : descendants) {
            try {
                descendant.onExit().get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // Best-effort await
            }
        }
        try {
            process.waitFor(2, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private String readBoundedOutput(Path outputLog) throws IOException {
        try (InputStream in = Files.newInputStream(outputLog)) {
            byte[] bytes = in.readNBytes(MAX_OUTPUT_BYTES + 1);
            if (bytes.length > MAX_OUTPUT_BYTES) {
                return new String(bytes, 0, MAX_OUTPUT_BYTES, StandardCharsets.UTF_8) + "\n...[output truncated]";
            }
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
