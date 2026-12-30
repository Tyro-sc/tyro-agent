package sc.tyro.agent.cli;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import sc.tyro.agent.config.FactoryOptions;
import sc.tyro.agent.orchestrator.FactoryOrchestrator;
import sc.tyro.agent.orchestrator.FactoryRunResult;

@Component
@ConditionalOnProperty(name = "factory.cli.enabled", havingValue = "true", matchIfMissing = true)
public class FactoryCliRunner implements ApplicationRunner, ExitCodeGenerator {

    private static final Logger log = LoggerFactory.getLogger(FactoryCliRunner.class);

    private final FactoryOrchestrator orchestrator;
    private final String geminiApiKey;
    private int exitCode = 0;

    public FactoryCliRunner(
            FactoryOrchestrator orchestrator,
            @Value("${spring.ai.google.genai.api-key:}") String geminiApiKey
    ) {
        this.orchestrator = orchestrator;
        this.geminiApiKey = geminiApiKey;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (args.containsOption("help")) {
            printUsage();
            this.exitCode = 0;
            return;
        }
        try {
            FactoryOptions options = FactoryOptions.from(args);
            if ("google-genai".equals(options.provider()) && (geminiApiKey == null || geminiApiKey.isBlank())) {
                System.err.println("Error: GEMINI_API_KEY (or spring.ai.google.genai.api-key) is required for provider 'google-genai'.");
                this.exitCode = 1;
                return;
            }

            FactoryRunResult result = orchestrator.run(options);
            System.out.println("Feature: " + result.plan().featureName());
            System.out.println("Generated test files: " + result.generatedFiles().size());
            if (!result.guardrailWarnings().isEmpty()) {
                System.out.println("Guardrail warnings: " + result.guardrailWarnings().size());
            }
            System.out.println("Dispatch: " + result.dispatchResult().message());
            this.exitCode = result.dispatchResult().success()
                    ? 0
                    : (result.dispatchResult().exitCode() == 0 ? 1 : result.dispatchResult().exitCode());
        } catch (Exception e) {
            log.debug("Factory execution failed", e);
            System.err.println("Error: " + e.getMessage());
            this.exitCode = 1;
        }
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }

    private void printUsage() {
        System.out.println("""
                Usage: tyro-agent [OPTIONS]
                  --input=<dir>                Input workspace folder (default: /workspace/input)
                  --output=<dir>               Target project root (default: /workspace/output)
                  --package=<pkg>              Target Groovy test package (default: sc.tyro.generated)
                  --overwrite                  Allow overwriting existing .groovy test files
                  --dispatch=file|command      Dispatch mode (default: file)
                  --dispatch-command=<cmd>     Command template for --dispatch=command
                  --provider=<name>            AI provider (default: google-genai)
                  --model=<model>              Override configured model name
                  --bundle-docs=<dir>          Optional extra Tyro bundle documentation directory
                  --dry-run                    Run Stage 1 analysis only and write test-plan.json
                  --help                       Show this usage help
                """);
    }
}
