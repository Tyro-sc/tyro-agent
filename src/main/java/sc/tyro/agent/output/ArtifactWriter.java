package sc.tyro.agent.output;

import org.springframework.stereotype.Service;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class ArtifactWriter {

    private static final String METADATA_DIR = ".tyro-factory";
    private static final Pattern VALID_PACKAGE =
            Pattern.compile("^[a-zA-Z_][a-zA-Z0-9_]*(\\.[a-zA-Z_][a-zA-Z0-9_]*)*$");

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
        Path metaDir = normalizedOutput.resolve(METADATA_DIR);
        Path planFile = metaDir.resolve("test-plan.json");
        preflightMetadataTargets(normalizedOutput, metaDir, List.of(planFile));
        try {
            Files.createDirectories(metaDir);
            writeMetadataFile(normalizedOutput, planFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(plan));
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
        if (packageName == null || !VALID_PACKAGE.matcher(packageName).matches()) {
            throw new IllegalArgumentException(
                    "Invalid packageName '" + packageName + "'. Must be a valid Java/Groovy package name.");
        }
        if (suite == null) {
            throw new IllegalArgumentException("GeneratedTestSuite must not be null.");
        }

        Path normalizedOutput = outputDir.toAbsolutePath().normalize();
        Path packageDir = normalizedOutput.resolve("src/test/groovy")
                .resolve(packageName.replace('.', '/'))
                .toAbsolutePath()
                .normalize();

        assertNoSymlinkBetween(normalizedOutput, packageDir);
        List<PendingWrite> pendingWrites = validateAndResolve(normalizedOutput, packageDir, overwrite, suite.files());

        Path metaDir = normalizedOutput.resolve(METADATA_DIR);
        Path planFile = metaDir.resolve("test-plan.json");
        Path handoffFile = metaDir.resolve("handoff.md");
        Path manifestFile = metaDir.resolve("manifest.json");
        preflightMetadataTargets(normalizedOutput, metaDir, List.of(planFile, handoffFile, manifestFile));

        try {
            List<Path> writtenTestFiles = new ArrayList<>();
            for (PendingWrite pending : pendingWrites) {
                Files.createDirectories(pending.target().getParent());
                assertNoSymlinkBetween(normalizedOutput, pending.target());
                writeTestFile(pending.target(), pending.content(), overwrite);
                writtenTestFiles.add(pending.target());
            }

            Files.createDirectories(metaDir);
            writeMetadataFile(normalizedOutput, planFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(plan));
            writeMetadataFile(
                    normalizedOutput,
                    handoffFile,
                    renderHandoffMarkdown(normalizedOutput, plan, suite, writtenTestFiles, guardrailWarnings)
            );

            Map<String, Object> manifest = new LinkedHashMap<>();
            manifest.put("featureName", plan.featureName());
            manifest.put("packageName", packageName);
            manifest.put("testFiles", writtenTestFiles.stream().map(p -> toProjectRelative(normalizedOutput, p)).toList());
            manifest.put("planFile", toProjectRelative(normalizedOutput, planFile));
            manifest.put("handoffFile", toProjectRelative(normalizedOutput, handoffFile));
            manifest.put("guardrailWarnings", guardrailWarnings == null ? List.of() : guardrailWarnings);
            writeMetadataFile(normalizedOutput, manifestFile, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(manifest));

            return new WrittenArtifacts(List.copyOf(writtenTestFiles), planFile, handoffFile, manifestFile);
        } catch (FileAlreadyExistsException e) {
            throw new IllegalStateException(
                    "Target test file already exists: " + e.getFile() + ". Re-run with --overwrite to replace it.", e);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write generated artifacts under " + normalizedOutput, e);
        }
    }

    private void preflightMetadataTargets(Path outputRoot, Path metaDir, List<Path> metadataFiles) {
        assertNoSymlinkBetween(outputRoot, metaDir);
        if (Files.exists(metaDir, LinkOption.NOFOLLOW_LINKS) && !Files.isDirectory(metaDir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Metadata directory path exists as a non-directory: " + metaDir);
        }
        for (Path metadataFile : metadataFiles) {
            assertNoSymlinkBetween(outputRoot, metadataFile);
            if (Files.isDirectory(metadataFile, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Metadata path is an existing directory: " + metadataFile);
            }
        }
    }

    private void writeTestFile(Path target, String content, boolean overwrite) throws IOException {
        if (overwrite) {
            atomicReplace(target, content);
        } else {
            Files.writeString(target, content, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        }
    }

    private void writeMetadataFile(Path outputRoot, Path target, String content) throws IOException {
        assertNoSymlinkBetween(outputRoot, target);
        if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Metadata path is a directory: " + target);
        }
        atomicReplace(target, content);
    }

    private void atomicReplace(Path target, String content) throws IOException {
        Path parent = target.getParent();
        Path tmp = Files.createTempFile(parent, ".tyro-tmp-", ".tmp");
        try {
            Files.writeString(tmp, content, StandardCharsets.UTF_8, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            try {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(tmp);
            } catch (IOException ignored) {
                // Best-effort cleanup
            }
            throw e;
        }
    }

    private List<PendingWrite> validateAndResolve(
            Path outputRoot,
            Path packageDir,
            boolean overwrite,
            List<GeneratedTestSuite.GeneratedFile> files
    ) {
        if (files == null || files.isEmpty()) {
            throw new IllegalArgumentException("No generated files to write.");
        }
        List<PendingWrite> pending = new ArrayList<>();
        Set<Path> seenTargets = new HashSet<>();
        for (GeneratedTestSuite.GeneratedFile file : files) {
            if (file == null) {
                throw new IllegalArgumentException("Generated file entry must not be null.");
            }
            String rel = file.relativePath();
            if (rel == null || rel.isBlank()) {
                throw new IllegalArgumentException("Generated file has a blank relativePath.");
            }
            Path relPath = Path.of(rel);
            if (relPath.isAbsolute()) {
                throw new IllegalArgumentException("Generated file path must be relative: " + rel);
            }
            Path target = packageDir.resolve(relPath).toAbsolutePath().normalize();
            if (!target.startsWith(packageDir) || target.equals(packageDir)) {
                throw new IllegalArgumentException("Generated file path escapes target package directory: " + rel);
            }
            if (!seenTargets.add(target)) {
                throw new IllegalArgumentException("Duplicate generated file path: " + rel);
            }
            assertNoSymlinkBetween(outputRoot, target);
            if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Generated file target is an existing directory: " + rel);
            }
            if (!overwrite && Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalStateException(
                        "Target test file already exists: " + target + ". Re-run with --overwrite to replace it.");
            }
            pending.add(new PendingWrite(target, file.content() == null ? "" : file.content()));
        }

        for (PendingWrite candidate : pending) {
            Path parent = candidate.target().getParent();
            while (parent != null && parent.startsWith(packageDir) && !parent.equals(packageDir)) {
                if (seenTargets.contains(parent)) {
                    throw new IllegalArgumentException(
                            "Generated file path conflicts with another file used as a parent directory: " + candidate.target());
                }
                parent = parent.getParent();
            }
        }
        return pending;
    }

    private void assertNoSymlinkBetween(Path outputRoot, Path target) {
        if (!target.startsWith(outputRoot)) {
            throw new IllegalArgumentException("Target path escapes output directory: " + target);
        }
        Path current = outputRoot;
        if (Files.isSymbolicLink(current)) {
            throw new IllegalArgumentException("Refusing to write through symlink output directory: " + current);
        }
        Path relative = outputRoot.relativize(target);
        for (Path segment : relative) {
            if (segment.toString().isEmpty()) {
                continue;
            }
            current = current.resolve(segment);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException("Refusing to traverse or write through symlink: " + current);
            }
        }
    }

    private String toProjectRelative(Path outputRoot, Path path) {
        return outputRoot.relativize(path).toString().replace('\\', '/');
    }

    private String renderHandoffMarkdown(
            Path outputRoot,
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
            sb.append("- `").append(toProjectRelative(outputRoot, path)).append("`\n");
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
