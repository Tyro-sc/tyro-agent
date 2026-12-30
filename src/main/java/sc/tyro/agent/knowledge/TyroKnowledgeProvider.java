package sc.tyro.agent.knowledge;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import sc.tyro.agent.workspace.WorkspaceInput;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class TyroKnowledgeProvider {

    private static final String CORE_KNOWLEDGE_PATH = "tyro-knowledge/tyro-dsl-core.md";
    private static final String ANALYZE_PROMPT_PATH = "prompts/analyze-system.st";
    private static final String GENERATE_PROMPT_PATH = "prompts/generate-system.st";

    public String buildKnowledgeContext(List<WorkspaceInput.TextDocument> bundleDocs) {
        StringBuilder sb = new StringBuilder(readClasspathResource(CORE_KNOWLEDGE_PATH));
        if (bundleDocs != null && !bundleDocs.isEmpty()) {
            sb.append("\n\n## Custom Component Bundles\n");
            for (WorkspaceInput.TextDocument doc : bundleDocs) {
                sb.append("\n### ").append(doc.filename()).append("\n\n");
                sb.append(doc.content()).append("\n");
            }
        }
        return sb.toString();
    }

    public String analyzeSystemPrompt() {
        return readClasspathResource(ANALYZE_PROMPT_PATH);
    }

    public String generateSystemPrompt() {
        return readClasspathResource(GENERATE_PROMPT_PATH);
    }

    private String readClasspathResource(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to load classpath resource: " + path, e);
        }
    }
}
