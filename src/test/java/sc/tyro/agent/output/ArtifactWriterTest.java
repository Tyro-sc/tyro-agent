package sc.tyro.agent.output;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArtifactWriterTest {

    private final ArtifactWriter writer = new ArtifactWriter(new ObjectMapper());

    private UiTestPlan samplePlan() {
        return new UiTestPlan(
                "Login",
                "/login",
                "User authentication screen",
                List.of(new UiTestPlan.ComponentSpec("email", "Field", "Email", "Email input")),
                List.of(new UiTestPlan.TestScenario("Valid login", "happy-path", List.of("Fill email"), List.of("Visible"))),
                List.of("Confirm redirect URL")
        );
    }

    @Test
    void writesGroovyTestsUnderPackageDirAndMetadataUnderDotTyroFactory(@TempDir Path output) throws Exception {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "package com.acme.ui\nclass LoginPageTest {}")),
                List.of("Assumed localhost:8080"),
                List.of("Compile Groovy tests", "Run Tyro suite")
        );

        ArtifactWriter.WrittenArtifacts written = writer.writeAll(
                output,
                "com.acme.ui",
                false,
                samplePlan(),
                suite,
                List.of("Minor warning")
        );

        Path expectedTest = output.resolve("src/test/groovy/com/acme/ui/LoginPageTest.groovy");
        assertThat(written.testFiles()).containsExactly(expectedTest);
        assertThat(expectedTest).exists();
        assertThat(Files.readString(expectedTest)).contains("class LoginPageTest");

        assertThat(written.planFile()).isEqualTo(output.resolve(".tyro-factory/test-plan.json")).exists();
        assertThat(written.manifestFile()).isEqualTo(output.resolve(".tyro-factory/manifest.json")).exists();
        assertThat(written.handoffFile()).isEqualTo(output.resolve(".tyro-factory/handoff.md")).exists();
        assertThat(Files.readString(written.handoffFile()))
                .contains("Login")
                .contains("Assumed localhost:8080")
                .contains("Compile Groovy tests")
                .contains("Minor warning")
                .contains("Confirm redirect URL");
    }

    @Test
    void rejectsPathTraversalInRelativePath(@TempDir Path output) {
        var traversalSuite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("../../evil.groovy", "bad")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), traversalSuite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("escapes");

        var absoluteSuite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("/tmp/evil.groovy", "bad")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), absoluteSuite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("relative");
    }

    @Test
    void failsAllOrNothingWhenSecondFileCollidesAndOverwriteIsFalse(@TempDir Path output) throws Exception {
        Path packageDir = Files.createDirectories(output.resolve("src/test/groovy/com/acme/ui"));
        Path existingSecond = packageDir.resolve("ExistingTest.groovy");
        Files.writeString(existingSecond, "hand-edited");

        var suite = new GeneratedTestSuite(
                List.of(
                        new GeneratedTestSuite.GeneratedFile("BrandNewTest.groovy", "new content"),
                        new GeneratedTestSuite.GeneratedFile("ExistingTest.groovy", "overwrite attempt")
                ),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), suite, List.of()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("--overwrite");

        assertThat(packageDir.resolve("BrandNewTest.groovy")).doesNotExist();
        assertThat(Files.readString(existingSecond)).isEqualTo("hand-edited");
    }

    @Test
    void overwritesExistingTestFileWhenOverwriteIsTrue(@TempDir Path output) throws Exception {
        Path packageDir = Files.createDirectories(output.resolve("src/test/groovy/com/acme/ui"));
        Path existing = packageDir.resolve("LoginPageTest.groovy");
        Files.writeString(existing, "old");

        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "updated")),
                List.of(),
                List.of()
        );

        writer.writeAll(output, "com.acme.ui", true, samplePlan(), suite, List.of());

        assertThat(Files.readString(existing)).isEqualTo("updated");
    }

    @Test
    void writePlanOnlyWritesOnlyTestPlanJson(@TempDir Path output) {
        Path planFile = writer.writePlanOnly(output, samplePlan());

        assertThat(planFile).isEqualTo(output.resolve(".tyro-factory/test-plan.json")).exists();
        assertThat(output.resolve("src")).doesNotExist();
    }

    @Test
    void normalizesRelativeOutputDirToAbsolutePaths(@TempDir Path tempDir) throws Exception {
        Path relativeOutput = Path.of("").toAbsolutePath().relativize(tempDir.resolve("rel-out"));
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "package com.acme.ui\nclass LoginPageTest {}")),
                List.of(),
                List.of()
        );

        ArtifactWriter.WrittenArtifacts written = writer.writeAll(
                relativeOutput, "com.acme.ui", false, samplePlan(), suite, List.of()
        );

        assertThat(written.planFile()).isAbsolute();
        assertThat(written.handoffFile()).isAbsolute();
        assertThat(written.manifestFile()).isAbsolute();
        assertThat(Files.readString(written.handoffFile()))
                .contains("src/test/groovy/com/acme/ui/LoginPageTest.groovy")
                .doesNotContain(tempDir.toAbsolutePath().toString());
        assertThat(Files.readString(written.manifestFile()))
                .contains("src/test/groovy/com/acme/ui/LoginPageTest.groovy")
                .contains(".tyro-factory/handoff.md")
                .doesNotContain(tempDir.toAbsolutePath().toString());
    }

    @Test
    void rejectsInvalidPackageNameAtWriterBoundary(@TempDir Path output) {
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "class LoginPageTest {}")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "/tmp/elsewhere", false, samplePlan(), suite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("packageName");
    }

    @Test
    void rejectsDuplicateNormalizedTargetsAndDirectoryDestinations(@TempDir Path output) throws Exception {
        var duplicateSuite = new GeneratedTestSuite(
                List.of(
                        new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "first"),
                        new GeneratedTestSuite.GeneratedFile("./LoginPageTest.groovy", "second")
                ),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), duplicateSuite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Duplicate");

        Path packageDir = Files.createDirectories(output.resolve("src/test/groovy/com/acme/ui"));
        Files.createDirectories(packageDir.resolve("SubDir.groovy"));
        var dirTargetSuite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("SubDir.groovy", "content")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", true, samplePlan(), dirTargetSuite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("directory");
    }

    @Test
    void rejectsSymlinkEscapesForMetadataAndPackageDirectories(@TempDir Path tempDir) throws Exception {
        Path externalDir = Files.createDirectories(tempDir.resolve("external"));
        Path output = Files.createDirectories(tempDir.resolve("output"));
        Files.createSymbolicLink(output.resolve(".tyro-factory"), externalDir);

        assertThatThrownBy(() -> writer.writePlanOnly(output, samplePlan()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("symlink");

        Path output2 = Files.createDirectories(tempDir.resolve("output2"));
        Path srcTest = Files.createDirectories(output2.resolve("src/test"));
        Files.createSymbolicLink(srcTest.resolve("groovy"), externalDir);
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "class LoginPageTest {}")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output2, "com.acme.ui", false, samplePlan(), suite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("symlink");
    }

    @Test
    void preflightsMetadataDirectoriesBeforeWritingAnyTests(@TempDir Path output) throws Exception {
        Files.createDirectories(output.resolve(".tyro-factory/manifest.json"));
        var suite = new GeneratedTestSuite(
                List.of(new GeneratedTestSuite.GeneratedFile("LoginPageTest.groovy", "class LoginPageTest {}")),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), suite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("directory");

        assertThat(output.resolve("src/test/groovy/com/acme/ui/LoginPageTest.groovy")).doesNotExist();
    }

    @Test
    void rejectsAncestorDescendantTargetConflictsBeforeWriting(@TempDir Path output) {
        var suite = new GeneratedTestSuite(
                List.of(
                        new GeneratedTestSuite.GeneratedFile("Outer.groovy", "first"),
                        new GeneratedTestSuite.GeneratedFile("Outer.groovy/InnerTest.groovy", "second")
                ),
                List.of(),
                List.of()
        );

        assertThatThrownBy(() -> writer.writeAll(output, "com.acme.ui", false, samplePlan(), suite, List.of()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("conflicts");

        assertThat(output.resolve("src/test/groovy/com/acme/ui/Outer.groovy")).doesNotExist();
    }
}
