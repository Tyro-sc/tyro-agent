package sc.tyro.agent.config;

import org.springframework.boot.ApplicationArguments;
import sc.tyro.agent.model.DispatchMode;

import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

public record FactoryOptions(
        Path inputDir,
        Path outputDir,
        String packageName,
        boolean overwrite,
        DispatchMode dispatchMode,
        String dispatchCommand,
        String provider,
        String model,
        boolean dryRun,
        Path bundleDocsDir
) {
    private static final Pattern VALID_PACKAGE =
            Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)*$");

    public static FactoryOptions from(ApplicationArguments args) {
        Path inputDir = Path.of(optionOrDefault(args, "input", "/workspace/input"));
        Path outputDir = Path.of(optionOrDefault(args, "output", "/workspace/output"));
        String packageName = optionOrDefault(args, "package", "sc.tyro.generated");
        if (!VALID_PACKAGE.matcher(packageName).matches()) {
            throw new IllegalArgumentException(
                    "Invalid --package value '" + packageName + "'. Must be a valid Java/Groovy package name.");
        }

        boolean overwrite = booleanOption(args, "overwrite");
        DispatchMode dispatchMode = DispatchMode.fromOption(optionOrDefault(args, "dispatch", "file"));
        String dispatchCommand = optionalValue(args, "dispatch-command");
        if (dispatchMode == DispatchMode.COMMAND && (dispatchCommand == null || dispatchCommand.isBlank())) {
            throw new IllegalArgumentException(
                    "--dispatch-command is required when --dispatch=command is selected.");
        }

        String provider = optionOrDefault(args, "provider", "google-genai");
        String model = optionalValue(args, "model");
        boolean dryRun = booleanOption(args, "dry-run");
        String bundleDocs = optionalValue(args, "bundle-docs");
        Path bundleDocsDir = (bundleDocs == null || bundleDocs.isBlank()) ? null : Path.of(bundleDocs);

        return new FactoryOptions(
                inputDir,
                outputDir,
                packageName,
                overwrite,
                dispatchMode,
                dispatchCommand,
                provider,
                model,
                dryRun,
                bundleDocsDir
        );
    }

    private static boolean booleanOption(ApplicationArguments args, String name) {
        if (!args.containsOption(name)) {
            return false;
        }
        String value = optionalValue(args, name);
        if (value == null || value.isBlank()) {
            return true;
        }
        if ("true".equalsIgnoreCase(value)) {
            return true;
        }
        if ("false".equalsIgnoreCase(value)) {
            return false;
        }
        throw new IllegalArgumentException(
                "Invalid --" + name + " value '" + value + "'. Supported values: true, false");
    }

    private static String optionOrDefault(ApplicationArguments args, String name, String defaultValue) {
        String value = optionalValue(args, name);
        return (value == null || value.isBlank()) ? defaultValue : value;
    }

    private static String optionalValue(ApplicationArguments args, String name) {
        List<String> values = args.getOptionValues(name);
        if (values == null || values.isEmpty()) {
            return null;
        }
        return values.getLast();
    }
}
