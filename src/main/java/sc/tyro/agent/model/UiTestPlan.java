package sc.tyro.agent.model;

import java.util.List;

public record UiTestPlan(
        String featureName,
        String routeHint,
        String summary,
        List<ComponentSpec> components,
        List<TestScenario> scenarios,
        List<String> openQuestions
) {
    public record ComponentSpec(
            String name,
            String tyroType,
            String labelOrText,
            String purpose
    ) {
    }

    public record TestScenario(
            String name,
            String category,
            List<String> steps,
            List<String> assertions
    ) {
    }
}
