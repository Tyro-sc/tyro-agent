package sc.tyro.agent.workspace;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.MimeTypeUtils;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkspaceLoaderTest {

    private final WorkspaceLoader loader = new WorkspaceLoader();

    @Test
    void loadsStoriesAnalysesWireframesAndBundlesInSortedOrder(@TempDir Path tempDir) throws Exception {
        Path input = tempDir.resolve("input");
        Path extraBundles = tempDir.resolve("extra-bundles");
        Files.createDirectories(input.resolve("stories"));
        Files.createDirectories(input.resolve("analysis"));
        Files.createDirectories(input.resolve("wireframes"));
        Files.createDirectories(input.resolve("bundles"));
        Files.createDirectories(extraBundles);

        Files.writeString(input.resolve("stories/02-errors.md"), "Error story");
        Files.writeString(input.resolve("stories/01-login.txt"), "Login story");
        Files.writeString(input.resolve("analysis/rules.md"), "Password >= 8 chars");
        Files.write(input.resolve("wireframes/b-mobile.jpg"), new byte[]{1, 2});
        Files.write(input.resolve("wireframes/a-desktop.png"), new byte[]{3, 4});
        Files.write(input.resolve("wireframes/c-modal.webp"), new byte[]{5, 6});
        Files.writeString(input.resolve("bundles/custom.adoc"), "== Custom bundle");
        Files.writeString(extraBundles.resolve("spartan1.md"), "# Spartan1");

        WorkspaceInput loaded = loader.load(input, extraBundles);

        assertThat(loaded.stories()).extracting(WorkspaceInput.TextDocument::filename)
                .containsExactly("01-login.txt", "02-errors.md");
        assertThat(loaded.analyses()).extracting(WorkspaceInput.TextDocument::filename)
                .containsExactly("rules.md");
        assertThat(loaded.wireframes()).extracting(WorkspaceInput.WireframeImage::filename)
                .containsExactly("a-desktop.png", "b-mobile.jpg", "c-modal.webp");
        assertThat(loaded.wireframes().get(0).mimeType()).isEqualTo(MimeTypeUtils.IMAGE_PNG);
        assertThat(loaded.wireframes().get(1).mimeType()).isEqualTo(MimeTypeUtils.IMAGE_JPEG);
        assertThat(loaded.wireframes().get(2).mimeType().toString()).isEqualTo("image/webp");
        assertThat(loaded.bundleDocs()).extracting(WorkspaceInput.TextDocument::filename)
                .containsExactly("custom.adoc", "spartan1.md");
    }

    @Test
    void ignoresDotfilesUnsupportedExtensionsAndBlankFiles(@TempDir Path tempDir) throws Exception {
        Path stories = Files.createDirectories(tempDir.resolve("stories"));
        Files.writeString(stories.resolve(".DS_Store"), "junk");
        Files.writeString(stories.resolve("spec.pdf"), "binary");
        Files.writeString(stories.resolve("blank.md"), "   \n\t  ");
        Files.writeString(stories.resolve("login.md"), "As a user I can log in");

        WorkspaceInput loaded = loader.load(tempDir, null);

        assertThat(loaded.stories()).extracting(WorkspaceInput.TextDocument::filename)
                .containsExactly("login.md");
        assertThat(loaded.analyses()).isEmpty();
        assertThat(loaded.wireframes()).isEmpty();
    }

    @Test
    void failsWhenInputDirectoryDoesNotExist(@TempDir Path tempDir) {
        Path missing = tempDir.resolve("does-not-exist");

        assertThatThrownBy(() -> loader.load(missing, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("does not exist");
    }

    @Test
    void failsWhenNoUsableSpecsOrWireframesFound(@TempDir Path tempDir) throws Exception {
        Path stories = Files.createDirectories(tempDir.resolve("stories"));
        Files.writeString(stories.resolve(".hidden.md"), "ignored");
        Files.writeString(stories.resolve("empty.md"), "   ");

        assertThatThrownBy(() -> loader.load(tempDir, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("No usable");
    }
}
