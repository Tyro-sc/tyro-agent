package sc.tyro.agent.workspace;

import org.springframework.util.MimeType;

import java.util.List;

public record WorkspaceInput(
        List<TextDocument> stories,
        List<TextDocument> analyses,
        List<WireframeImage> wireframes,
        List<TextDocument> bundleDocs
) {
    public record TextDocument(String filename, String content) {
    }

    public record WireframeImage(String filename, byte[] bytes, MimeType mimeType) {
    }
}
