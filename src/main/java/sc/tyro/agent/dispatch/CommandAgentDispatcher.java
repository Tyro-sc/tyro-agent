package sc.tyro.agent.dispatch;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import sc.tyro.agent.model.DispatchMode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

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

        Process process = null;
        Thread drainThread = null;
        try {
            ProcessBuilder builder = new ProcessBuilder("sh", "-c", resolvedCommand)
                    .directory(outputDir.toFile())
                    .redirectErrorStream(true);
            builder.environment().put("TYRO_HANDOFF_FILE", handoffFile.toString());
            builder.environment().put("TYRO_OUTPUT_DIR", outputDir.toString());
            builder.environment().put("TYRO_MANIFEST_FILE", manifestFile.toString());

            process = builder.start();
            process.getOutputStream().close();

            ByteArrayOutputStream captured = new ByteArrayOutputStream();
            AtomicBoolean truncated = new AtomicBoolean(false);
            InputStream mergedStream = process.getInputStream();
            drainThread = Thread.ofPlatform().daemon(true).name("tyro-dispatch-drain").start(() ->
                    drainBounded(mergedStream, captured, truncated));

            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                destroyProcessTree(process);
                joinQuietly(drainThread);
                return new DispatchResult(false, 124, "Dispatch command timed out after " + timeout);
            }
            joinQuietly(drainThread);
            String output = captured.toString(StandardCharsets.UTF_8);
            if (truncated.get()) {
                output = output + "\n...[output truncated]";
            }
            int exitCode = process.exitValue();
            return new DispatchResult(exitCode == 0, exitCode, output.trim());
        } catch (InterruptedException e) {
            if (process != null) {
                destroyProcessTree(process);
            }
            if (drainThread != null) {
                joinQuietly(drainThread);
            }
            Thread.currentThread().interrupt();
            return new DispatchResult(false, 1, "Dispatch command interrupted: " + e.getMessage());
        } catch (IOException e) {
            return new DispatchResult(false, 1, "Failed to run dispatch command: " + e.getMessage());
        }
    }

    private void drainBounded(InputStream in, ByteArrayOutputStream out, AtomicBoolean truncated) {
        byte[] buffer = new byte[4096];
        try (in) {
            int read;
            while ((read = in.read(buffer)) != -1) {
                int remaining = MAX_OUTPUT_BYTES - out.size();
                if (remaining > 0) {
                    int toWrite = Math.min(read, remaining);
                    out.write(buffer, 0, toWrite);
                    if (toWrite < read) {
                        truncated.set(true);
                    }
                } else {
                    truncated.set(true);
                }
            }
        } catch (IOException ignored) {
            // Stream closed when process exits or is forcibly destroyed
        }
    }

    private void joinQuietly(Thread thread) {
        try {
            thread.join(2000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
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

    private String shellQuote(String value) {
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }
}
