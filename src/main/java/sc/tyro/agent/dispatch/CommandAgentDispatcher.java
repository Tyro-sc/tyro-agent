package sc.tyro.agent.dispatch;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import sc.tyro.agent.model.DispatchMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

@Component
public class CommandAgentDispatcher implements AgentDispatcher {

    private static final long DEFAULT_TIMEOUT_SECONDS = 900;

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

        try {
            Process process = new ProcessBuilder("sh", "-c", resolvedCommand)
                    .directory(outputDir.toFile())
                    .redirectErrorStream(true)
                    .start();
            process.getOutputStream().close();

            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                process.waitFor(2, TimeUnit.SECONDS);
                return new DispatchResult(false, 124, "Dispatch command timed out after " + timeout);
            }
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.exitValue();
            return new DispatchResult(exitCode == 0, exitCode, output.trim());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new DispatchResult(false, 1, "Dispatch command interrupted: " + e.getMessage());
        } catch (IOException e) {
            return new DispatchResult(false, 1, "Failed to run dispatch command: " + e.getMessage());
        }
    }

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
