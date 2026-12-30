package sc.tyro.agent.output;

import org.springframework.stereotype.Service;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ArtifactWriter {

    private static final String METADATA_DIR = ".tyro-factory";

    private final ObjectMapper objectMapper;

    public ArtifactWriter(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public record WrittenArtifacts(
            List<Path> testFiles,
            Path planFile,
            Path handoffFile,
            Path manifestFile
    ) {
    }

    public Path writePlanOnly(Path outputDir, UiTestPlan plan) {
        Path normalizedOutput = outputDir.toAbsolutePath().normalize();
        try {
            Path metaDir = Files.createDirectories(normalizedOutput.resolve(METADATA_DIR));
            Path planFile = metaDir.resolve("test-plan.json");
            Files.writeString(planFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(plan), StandardCharsets.UTF_8);
            return planFile;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write test-plan.json under " + normalizedOutput, e);
        }
    }

    public WrittenArtifacts writeAll(
            Path outputDir,
            String packageName,
            boolean overwrite,
            UiTestPlan plan,
            GeneratedTestSuite suite,
            List<String> guardrailWarnings
    ) {
        Path normalizedOutput = outputDir.toAbsolutePath().normalize();
        Path packageDir = normalizedOutput.resolve("src/test/groovy")
                .resolve(packageName.replace('.', '/'))
                .toAbsolutePath()
                .normalize();

        List<PendingWrite> pendingWrites = validateAndResolve(packageDir, overwrite, suite.files());

        try {
            List<Path> writtenTestFiles = new ArrayList<>();
            for (PendingWrite pending : pendingWrites) {
                Files.createDirectories(pending.target().getParent());
                Files.writeString(pending.target(), pending.content(), StandardCharsets.UTF_8);
                writtenTestFiles.add(pending.target());
            }

            Path planFile = writePlanOnly(outputDir, plan);
            Path metaDir = planFile.getParent();
            Path handoffFile = metaDir.resolve("handoff.md");
            Files.writeString(handoffFile, renderHandoffMarkdown(plan, suite, writtenTestFiles, guardrailWarnings), StandardCharsets.UTF_8);

            Path manifestFile = metaDir.resolve("manifest.json");
            Map<String, Object> manifest = new LinkedHashMap<>();
            manifest.put("featureName", plan.featureName());
            manifest.put("packageName", packageName);
            manifest.put("testFiles", writtenTestFiles.stream().map(Path::toString).toList());
            manifest.put("planFile", planFile.toString());
            manifest.put("handoffFile", handoffFile.toString());
            manifest.put("guardrailWarnings", guardrailWarnings == null ? List.of() : guardrailWarnings);
            Files.writeString(manifestFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest), StandardCharsets.UTF_8);

            return new WrittenArtifacts(List.copyOf(writtenTestFiles), planFile, handoffFile, manifestFile);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write generated artifacts under " + outputDir, e);
        }
    }

    private List<PendingWrite> validateAndResolve(
            Path packageDir,
            boolean overwrite,
            List<GeneratedTestSuite.GeneratedFile> files
    ) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("No generated files to write.");
        }
        List<PendingWrite> pending = new ArrayList<>();
        for (GeneratedTestSuite.GeneratedFile file : files) {
            String rel = file.relativePath();
            if (rel == null || rel.isBlank()) {
                throw new IllegalArgumentException("Generated file has a blank relativePath.");
            }
            Path relPath = Path.of(rel);
            if (relPath.isAbsolute()) {
                throw new IllegalArgumentException("Generated file path must be relative: " + rel);
            }
            Path target = packageDir.resolve(relPath).toAbsolutePath().normalize();
            if (!target.startsWith(packageDir)) {
                throw new IllegalArgumentException("Generated file path escapes target package directory: " + rel);
            }
            if (!overwrite && Files.exists(target)) {
                throw new IllegalStateException(
                        "Target test file already exists: " + target + ". Re-run with --overwrite to replace it.");
            }
            pending.add(new PendingWrite(target, file.content() == null ? "" : file.content()));
        }
        return pending;
    }

    private String renderHandoffMarkdown(
            UiTestPlan plan,
            GeneratedTestSuite suite,
            List<Path> writtenTestFiles,
            List<String> guardrailWarnings
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("# Tyro Factory Handoff — ").append(plan.featureName()).append("\n\n");
        sb.append("## Objective\n");
        sb.append("Harden and implement the UI for **").append(plan.featureName()).append("** (`").append(plan.routeHint()).append("`) so that all generated Tyro functional UI tests compile and pass.\n\n");
        sb.append("## Instructions for Downstream Coding Agent\n");
        sb.append("1. Compile the generated Groovy Tyro tests listed below.\n");
        sb.append("2. Implement or update the UI to satisfy every Tyro scenario and assertion.\n");
        sb.append("3. Run the Tyro test suite until all tests pass, and report any specification ambiguities.\n\n");

        sb.append("## Generated Test Files\n");
        for (Path path : writtenTestFiles) {
            sb.append("- `").append(path).append("`\n");
        }

        if (suite.assumptions() != null && !suite.assumptions().isEmpty()) {
            sb.append("\n## Assumptions\n");
            for (String assumption : suite.assumptions()) {
                sb.append("- ").append(assumption).append("\n");
            }
        }
        if (plan.openQuestions() != null && !plan.openQuestions().isEmpty()) {
            sb.append("\n## Open Questions\n");
            for (String question : plan.openQuestions()) {
                sb.append("- ").append(question).append("\n");
            }
        }
        if (suite.verificationChecklist() != null && !suite.verificationChecklist().isEmpty()) {
            sb.append("\n## Verification Checklist\n");
            for (String item : suite.verificationChecklist()) {
                sb.append("- [ ] ").append(item).append("\n");
            }
        }
        if (guardrailWarnings != null && !guardrailWarnings.isEmpty()) {
            sb.append("\n## Static Guardrail Warnings\n");
            for (String warning : guardrailWarnings) {
                sb.append("- WARNING: ").append(warning).append("\n");
            }
        }
        return sb.toString();
    }

    private record PendingWrite(Path target, String content) {
    }
}
