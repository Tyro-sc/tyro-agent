package sc.tyro.agent.model;

import java.util.List;

public record GeneratedTestSuite(
        List<GeneratedFile> files,
        List<String> assumptions,
        List<String> verificationChecklist
) {
    public record GeneratedFile(
            String relativePath,
            String content
    ) {
    }
}
