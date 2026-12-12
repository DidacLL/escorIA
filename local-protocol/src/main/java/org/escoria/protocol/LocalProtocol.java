package org.escoria.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** One UTF-8 JSON request and response per TCP connection. */
public final class LocalProtocol {
    private LocalProtocol() {}
    public static final ObjectMapper JSON = new ObjectMapper();
    public record Request(String action, String operation, String execution, String question, JsonNode value) {}
    public record Response(boolean ok, JsonNode data, String error) {
        public static Response success(Object data) { return new Response(true, JSON.valueToTree(data), null); }
        public static Response failure(String error) { return new Response(false, null, error); }
    }
}
