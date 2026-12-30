package sc.tyro.agent.knowledge;

import org.junit.jupiter.api.Test;
import sc.tyro.agent.workspace.WorkspaceInput;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TyroKnowledgeProviderTest {

    private final TyroKnowledgeProvider provider = new TyroKnowledgeProvider();

    @Test
    void loadsCoreTyroDslReference() {
        String context = provider.buildKnowledgeContext(List.of());

        assertThat(context)
                .contains("import static sc.tyro.core.Tyro.*")
                .contains("should {")
                .contains("heading(")
                .contains("field(")
                .contains("dropdown(")
                .contains("button(")
                .contains("clickOn")
                .contains("@ExtendWith(TyroExtension)");
    }

    @Test
    void appendsCustomBundleDocsWhenProvided() {
        var bundle = new WorkspaceInput.TextDocument("spartan1.adoc", "== Spartan1 DatePicker\nUse datePicker('Date')");

        String context = provider.buildKnowledgeContext(List.of(bundle));

        assertThat(context)
                .contains("Custom Component Bundles")
                .contains("spartan1.adoc")
                .contains("Spartan1 DatePicker");
    }

    @Test
    void loadsSystemPromptsFromClasspath() {
        assertThat(provider.analyzeSystemPrompt()).isNotBlank();
        assertThat(provider.generateSystemPrompt()).isNotBlank()
                .contains("org.openqa.selenium");
    }
}
