package sc.tyro.agent.config;

import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;

import static org.assertj.core.api.Assertions.assertThat;

class FactoryRuntimeHintsTest {

    @Test
    void registersReflectionHintsForStructuredOutputRecordsAndResourceHints() {
        RuntimeHints hints = new RuntimeHints();
        new FactoryRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertThat(RuntimeHintsPredicates.reflection().onType(UiTestPlan.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(UiTestPlan.ComponentSpec.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(UiTestPlan.TestScenario.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(GeneratedTestSuite.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.reflection().onType(GeneratedTestSuite.GeneratedFile.class)).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("tyro-knowledge/tyro-dsl-core.md")).accepts(hints);
        assertThat(RuntimeHintsPredicates.resource().forResource("prompts/analyze-system.st")).accepts(hints);
    }
}
