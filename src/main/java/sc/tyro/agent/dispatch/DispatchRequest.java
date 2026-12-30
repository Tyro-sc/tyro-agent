package sc.tyro.agent.dispatch;

import java.nio.file.Path;
import java.util.List;

public record DispatchRequest(
        Path outputDir,
        Path handoffFile,
        Path manifestFile,
        List<Path> testFiles,
        String commandTemplate
) {
}
