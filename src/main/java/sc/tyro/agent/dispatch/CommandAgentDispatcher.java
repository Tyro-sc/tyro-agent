package sc.tyro.agent.dispatch;

import org.springframework.stereotype.Component;
import sc.tyro.agent.model.DispatchMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@Component
public class CommandAgentDispatcher implements AgentDispatcher {

    @Override
    public DispatchMode mode() {
        return DispatchMode.COMMAND;
    }

    @Override
    public DispatchResult dispatch(DispatchRequest request) {
        if (request.commandTemplate() == null || request.commandTemplate().isBlank()) {
            throw new IllegalArgumentException("Command template is required for command dispatch.");
        }
        String resolvedCommand = request.commandTemplate()
                .replace("{{handoffFile}}", shellQuote(request.handoffFile().toString()))
                .replace("{{outputDir}}", shellQuote(request.outputDir().toString()))
                .replace("{{manifestFile}}", shellQuote(request.manifestFile().toString()));

        try {
            Process process = new ProcessBuilder("sh", "-c", resolvedCommand)
                    .directory(request.outputDir().toFile())
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int exitCode = process.waitFor();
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
