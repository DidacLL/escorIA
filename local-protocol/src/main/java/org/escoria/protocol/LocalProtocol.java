package org.escoria.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

/** Shared JSON configuration and the request/response envelope for the local connection. */
public final class LocalProtocol {
    private LocalProtocol() {}

    /** Configure once, before use by either application. Operations themselves use Java values. */
    public static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    /** Available Operation and the Java types of its input and output. */
    public record OperationDescription(String id, String inputType, String outputType) {}

    /** Execution and interaction snapshots returned to independent frontends. */
    public record Execution(String id, String operation, String status, String started,
                            String finished, JsonNode result, String error) {}
    public record Question(String id, String execution, String prompt) {}

    public record Request(String action, String operation, String execution, String question, JsonNode value) {}

    public record Response(boolean ok, JsonNode data, String error) {
        public static Response success(Object data) {
            return new Response(true, JSON.valueToTree(data), null);
        }

        public static Response failure(String error) {
            return new Response(false, null, error);
        }
    }
}
