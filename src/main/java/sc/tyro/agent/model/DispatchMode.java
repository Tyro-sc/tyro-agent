package sc.tyro.agent.model;

public enum DispatchMode {
    FILE,
    COMMAND;

    public static DispatchMode fromOption(String value) {
        if (value == null || value.isBlank()) {
            return FILE;
        }
        return switch (value.trim().toLowerCase()) {
            case "file" -> FILE;
            case "command" -> COMMAND;
            default -> throw new IllegalArgumentException(
                    "Invalid --dispatch mode '" + value + "'. Supported values: file, command");
        };
    }
}
