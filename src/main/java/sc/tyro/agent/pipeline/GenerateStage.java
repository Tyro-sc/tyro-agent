package sc.tyro.agent.pipeline;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import sc.tyro.agent.knowledge.TyroKnowledgeProvider;
import sc.tyro.agent.model.GeneratedTestSuite;
import sc.tyro.agent.model.UiTestPlan;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

@Service
public class GenerateStage {

    private final TyroKnowledgeProvider knowledgeProvider;
    private final ObjectMapper objectMapper;

    public GenerateStage(TyroKnowledgeProvider knowledgeProvider, ObjectMapper objectMapper) {
        this.knowledgeProvider = knowledgeProvider;
        this.objectMapper = objectMapper;
    }

    public GeneratedTestSuite generate(
            ChatClient client,
            UiTestPlan plan,
            String tyroKnowledge,
            String packageName,
            List<String> repairViolations
    ) {
        String planJson = objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(plan);
        StringBuilder sb = new StringBuilder();
        sb.append("## Target Groovy Package\n").append(packageName).append("\n\n");
        sb.append("## Tyro DSL Reference\n\n").append(tyroKnowledge).append("\n\n");
        sb.append("## UI Test Plan\n```json\n").append(planJson).append("\n```\n");

        if (repairViolations != null && !repairViolations.isEmpty()) {
            sb.append("\n## Repair Required (Fix All Violations Below)\n");
            for (String violation : repairViolations) {
                sb.append("- ").append(violation).append("\n");
            }
        }

        return client.prompt()
                .system(knowledgeProvider.generateSystemPrompt())
                .user(sb.toString())
                .call()
                .entity(GeneratedTestSuite.class);
    }
}
