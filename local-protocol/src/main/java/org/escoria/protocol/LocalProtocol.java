package org.escoria.protocol;

import java.util.List;
import java.util.Map;

/** Java objects exchanged between a frontend and the Core. */
public final class LocalProtocol {
    private LocalProtocol() {}

    /** Name, input, output and interfaces come from the Java class. */
    public record OperationInfo(String name, String input, String output,
                                Map<String, String> inputFields, Map<String, String> outputFields,
                                List<String> interfaces, String description) {}

    /** Editable Routine declaration and execution body. */
    public record Routine(String className, String inputType, String outputType, List<String> interfaces, String body, boolean resumable) {
        public Routine(String className, String inputType, String outputType, List<String> interfaces, String body) {
            this(className, inputType, outputType, interfaces, body, false);
        }
    }

    /** The result is a Java value. JSON is only its representation on the connection. */
    public record Execution(String id, String operation, String state, Object result, String error) {}

    /** A server-initiated message delivered to registered local frontends. */
    public record Event(String id, String type, Object value, String runId) {
        public Event(String id, String type, Object value) { this(id, type, value, null); }
    }

    public record Request(String action, String operation, String execution, String id, Object input) {
        public Request(String action, String operation, String execution, Object input) {
            this(action, operation, execution, null, input);
        }
    }
    public record Response(boolean success, Object value, String error) {}
}
