package sc.tyro.agent.pipeline;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import sc.tyro.agent.knowledge.TyroKnowledgeProvider;
import sc.tyro.agent.model.UiTestPlan;
import sc.tyro.agent.workspace.WorkspaceInput;

import java.util.List;

@Service
public class AnalyzeStage {

    private final TyroKnowledgeProvider knowledgeProvider;

    public AnalyzeStage(TyroKnowledgeProvider knowledgeProvider) {
        this.knowledgeProvider = knowledgeProvider;
    }

    public UiTestPlan analyze(ChatClient client, WorkspaceInput input, String tyroKnowledge) {
        String userText = buildUserPrompt(input, tyroKnowledge);
        List<Media> mediaList = input.wireframes().stream()
                .map(img -> new Media(img.mimeType(), new ByteArrayResource(img.bytes())))
                .toList();

        return client.prompt()
                .system(knowledgeProvider.analyzeSystemPrompt())
                .user(u -> {
                    u.text(userText);
                    if (!mediaList.isEmpty()) {
                        u.media(mediaList.toArray(Media[]::new));
                    }
                })
                .call()
                .entity(UiTestPlan.class);
    }

    private String buildUserPrompt(WorkspaceInput input, String tyroKnowledge) {
        StringBuilder sb = new StringBuilder();
        sb.append("## Tyro Component & DSL Reference\n\n").append(tyroKnowledge).append("\n\n");
        if (!input.stories().isEmpty()) {
            sb.append("## UI Stories\n");
            for (WorkspaceInput.TextDocument doc : input.stories()) {
                sb.append("\n### ").append(doc.filename()).append("\n").append(doc.content()).append("\n");
            }
        }
        if (!input.analyses().isEmpty()) {
            sb.append("\n## Business Analysis\n");
            for (WorkspaceInput.TextDocument doc : input.analyses()) {
                sb.append("\n### ").append(doc.filename()).append("\n").append(doc.content()).append("\n");
            }
        }
        if (!input.wireframes().isEmpty()) {
            sb.append("\n## Attached Wireframe Images\n");
            for (WorkspaceInput.WireframeImage img : input.wireframes()) {
                sb.append("- ").append(img.filename()).append(" (").append(img.mimeType()).append(")\n");
            }
        }
        return sb.toString();
    }
}
