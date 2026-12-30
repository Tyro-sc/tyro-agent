package sc.tyro.agent.dispatch;

public record DispatchResult(
        boolean success,
        int exitCode,
        String message
) {
}
