package sc.tyro.agent.config;

import org.springframework.aot.hint.MemberCategory;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;
import sc.tyro.agent.model.DispatchMode;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;

public class FactoryRuntimeHints implements RuntimeHintsRegistrar {

    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        MemberCategory[] categories = MemberCategory.values();
        hints.reflection().registerType(UiTestPlan.class, categories);
        hints.reflection().registerType(UiTestPlan.ComponentSpec.class, categories);
        hints.reflection().registerType(UiTestPlan.TestScenario.class, categories);
        hints.reflection().registerType(GeneratedTestSuite.class, categories);
        hints.reflection().registerType(GeneratedTestSuite.GeneratedFile.class, categories);
        hints.reflection().registerType(DispatchMode.class, categories);

        hints.resources().registerPattern("tyro-knowledge/*");
        hints.resources().registerPattern("prompts/*");
    }
}
