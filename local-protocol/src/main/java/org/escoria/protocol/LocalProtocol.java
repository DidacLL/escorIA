package org.escoria.protocol;

/** Java objects exchanged between a frontend and the Core. */
public final class LocalProtocol {
    private LocalProtocol() {}

    /** Input and output are the declared Java types of the Operation. */
    public record OperationInfo(String name, String input, String output, String description) {}

    /** The result is a Java value. JSON is only its representation on the connection. */
    public record Execution(String id, String operation, String state, Object result, String error) {}

    public record Request(String action, String operation, String execution, Object input) {}
    public record Response(boolean success, Object value, String error) {}
}
