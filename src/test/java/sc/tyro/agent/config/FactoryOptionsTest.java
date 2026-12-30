package sc.tyro.agent.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;
import sc.tyro.agent.model.DispatchMode;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FactoryOptionsTest {

    @Test
    void parsesDefaultsWhenNoArgsProvided() {
        var options = FactoryOptions.from(new DefaultApplicationArguments());

        assertThat(options.inputDir()).isEqualTo(Path.of("/workspace/input"));
        assertThat(options.outputDir()).isEqualTo(Path.of("/workspace/output"));
        assertThat(options.packageName()).isEqualTo("sc.tyro.generated");
        assertThat(options.overwrite()).isFalse();
        assertThat(options.dispatchMode()).isEqualTo(DispatchMode.FILE);
        assertThat(options.dispatchCommand()).isNull();
        assertThat(options.provider()).isEqualTo("google-genai");
        assertThat(options.model()).isNull();
        assertThat(options.dryRun()).isFalse();
        assertThat(options.bundleDocsDir()).isNull();
    }

    @Test
    void parsesExplicitCliFlags() {
        var args = new DefaultApplicationArguments(
                "--input=/tmp/in",
                "--output=/tmp/out",
                "--package=com.acme.ui.tests",
                "--overwrite",
                "--dispatch=command",
                "--dispatch-command=claude -p {{handoffFile}}",
                "--provider=google-genai",
                "--model=gemini-2.5-pro",
                "--dry-run",
                "--bundle-docs=/tmp/bundles"
        );

        var options = FactoryOptions.from(args);

        assertThat(options.inputDir()).isEqualTo(Path.of("/tmp/in"));
        assertThat(options.outputDir()).isEqualTo(Path.of("/tmp/out"));
        assertThat(options.packageName()).isEqualTo("com.acme.ui.tests");
        assertThat(options.overwrite()).isTrue();
        assertThat(options.dispatchMode()).isEqualTo(DispatchMode.COMMAND);
        assertThat(options.dispatchCommand()).isEqualTo("claude -p {{handoffFile}}");
        assertThat(options.provider()).isEqualTo("google-genai");
        assertThat(options.model()).isEqualTo("gemini-2.5-pro");
        assertThat(options.dryRun()).isTrue();
        assertThat(options.bundleDocsDir()).isEqualTo(Path.of("/tmp/bundles"));
    }

    @Test
    void failsWhenCommandDispatchMissingCommandTemplate() {
        var args = new DefaultApplicationArguments("--dispatch=command");

        assertThatThrownBy(() -> FactoryOptions.from(args))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--dispatch-command");
    }

    @Test
    void failsOnInvalidPackageName() {
        var args = new DefaultApplicationArguments("--package=123.bad..pkg");

        assertThatThrownBy(() -> FactoryOptions.from(args))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--package");
    }

    @Test
    void failsOnUnknownDispatchMode() {
        var args = new DefaultApplicationArguments("--dispatch=webhook");

        assertThatThrownBy(() -> FactoryOptions.from(args))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--dispatch");
    }

    @Test
    void honorsExplicitFalseBooleanFlags() {
        var args = new DefaultApplicationArguments("--overwrite=false", "--dry-run=false");

        var options = FactoryOptions.from(args);

        assertThat(options.overwrite()).isFalse();
        assertThat(options.dryRun()).isFalse();
    }

    @Test
    void failsOnInvalidBooleanFlagValue() {
        var args = new DefaultApplicationArguments("--overwrite=maybe");

        assertThatThrownBy(() -> FactoryOptions.from(args))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("--overwrite");
    }
}
