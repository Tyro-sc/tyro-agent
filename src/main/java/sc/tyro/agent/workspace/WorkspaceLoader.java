package sc.tyro.agent.workspace;

import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;

@Service
public class WorkspaceLoader {

    private static final Set<String> TEXT_EXTENSIONS = Set.of(".md", ".txt");
    private static final Set<String> BUNDLE_EXTENSIONS = Set.of(".adoc", ".md", ".txt");
    private static final MimeType IMAGE_WEBP = MimeType.valueOf("image/webp");

    public WorkspaceInput load(Path inputDir, Path extraBundleDocsDir) {
        if (inputDir == null || !Files.isDirectory(inputDir)) {
            throw new IllegalArgumentException("Input directory does not exist or is not a directory: " + inputDir);
        }

        List<WorkspaceInput.TextDocument> stories = loadTextDocs(inputDir.resolve("stories"), TEXT_EXTENSIONS);
        List<WorkspaceInput.TextDocument> analyses = loadTextDocs(inputDir.resolve("analysis"), TEXT_EXTENSIONS);
        List<WorkspaceInput.WireframeImage> wireframes = loadWireframes(inputDir.resolve("wireframes"));

        List<WorkspaceInput.TextDocument> bundleDocs = new ArrayList<>();
        bundleDocs.addAll(loadTextDocs(inputDir.resolve("bundles"), BUNDLE_EXTENSIONS));
        if (extraBundleDocsDir != null) {
            if (!Files.isDirectory(extraBundleDocsDir)) {
                throw new IllegalArgumentException("Bundle docs directory does not exist: " + extraBundleDocsDir);
            }
            bundleDocs.addAll(loadTextDocs(extraBundleDocsDir, BUNDLE_EXTENSIONS));
        }

        if (stories.isEmpty() && analyses.isEmpty() && wireframes.isEmpty()) {
            throw new IllegalArgumentException(
                    "No usable stories, analysis documents, or wireframe images found under " + inputDir);
        }

        return new WorkspaceInput(
                List.copyOf(stories),
                List.copyOf(analyses),
                List.copyOf(wireframes),
                List.copyOf(bundleDocs)
        );
    }

    private List<WorkspaceInput.TextDocument> loadTextDocs(Path dir, Set<String> allowedExtensions) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.list(dir)) {
            List<WorkspaceInput.TextDocument> docs = new ArrayList<>();
            List<Path> sorted = paths
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            for (Path path : sorted) {
                String name = path.getFileName().toString();
                if (name.startsWith(".") || !hasAllowedExtension(name, allowedExtensions)) {
                    continue;
                }
                String content = Files.readString(path, StandardCharsets.UTF_8);
                if (!content.isBlank()) {
                    docs.add(new WorkspaceInput.TextDocument(name, content));
                }
            }
            return docs;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read text documents from " + dir, e);
        }
    }

    private List<WorkspaceInput.WireframeImage> loadWireframes(Path dir) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> paths = Files.list(dir)) {
            List<WorkspaceInput.WireframeImage> images = new ArrayList<>();
            List<Path> sorted = paths
                    .filter(Files::isRegularFile)
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();
            for (Path path : sorted) {
                String name = path.getFileName().toString();
                if (name.startsWith(".")) {
                    continue;
                }
                MimeType mimeType = resolveImageMimeType(name);
                if (mimeType == null) {
                    continue;
                }
                byte[] bytes = Files.readAllBytes(path);
                if (bytes.length > 0) {
                    images.add(new WorkspaceInput.WireframeImage(name, bytes, mimeType));
                }
            }
            return images;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read wireframe images from " + dir, e);
        }
    }

    private boolean hasAllowedExtension(String filename, Set<String> allowedExtensions) {
        String lower = filename.toLowerCase(Locale.ROOT);
        for (String ext : allowedExtensions) {
            if (lower.endsWith(ext)) {
                return true;
            }
        }
        return false;
    }

    private MimeType resolveImageMimeType(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return MimeTypeUtils.IMAGE_PNG;
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return MimeTypeUtils.IMAGE_JPEG;
        }
        if (lower.endsWith(".webp")) {
            return IMAGE_WEBP;
        }
        return null;
    }
}
