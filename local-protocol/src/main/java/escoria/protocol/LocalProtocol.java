package escoria.protocol;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/** Framing and message envelopes shared by the resident core and its local frontends. */
public final class LocalProtocol {
    // Inspection can carry the actual bytes of a file in a Base64 value.
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
            .streamReadConstraints(StreamReadConstraints.builder().maxStringLength(Integer.MAX_VALUE).build())
            .build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    private final BufferedInputStream input;
    private final BufferedOutputStream output;

    /** Use one instance per socket and a single reader. The caller owns the socket. */
    public LocalProtocol(Socket socket) throws IOException {
        input = new BufferedInputStream(socket.getInputStream());
        output = new BufferedOutputStream(socket.getOutputStream());
    }

    /** Returns the next complete message, or null if the peer closed between frames. */
    public ObjectNode read() throws IOException {
        var frame = new ByteArrayOutputStream();
        int next;
        while ((next = input.read()) != '\n') {
            if (next == -1) {
                if (frame.size() == 0) {
                    return null;
                }
                throw new EOFException("Connection ended before the JSON message's newline");
            }
            frame.write(next);
        }
        String text = StandardCharsets.UTF_8.newDecoder()
                .decode(ByteBuffer.wrap(frame.toByteArray())).toString();
        if (JSON.readTree(text) instanceof ObjectNode object) {
            return object;
        }
        throw new IOException("Expected one JSON object per line");
    }

    /** Writes and flushes a complete frame before another response or event can be sent. */
    public synchronized void write(ObjectNode message) throws IOException {
        output.write(JSON.writeValueAsBytes(Objects.requireNonNull(message)));
        output.write('\n');
        output.flush();
    }

    public static ObjectNode request(String id, String method, ObjectNode params) {
        return JSON.createObjectNode().put("kind", "request")
                .put("id", Objects.requireNonNull(id))
                .put("method", Objects.requireNonNull(method))
                .set("params", Objects.requireNonNull(params));
    }

    public static ObjectNode success(String id, JsonNode result) {
        return JSON.createObjectNode().put("kind", "response")
                .put("id", Objects.requireNonNull(id)).put("ok", true)
                .set("result", Objects.requireNonNull(result));
    }

    /** A request without a usable ID can receive an error with a null ID. */
    public static ObjectNode failure(String id, String message) {
        ObjectNode response = JSON.createObjectNode().put("kind", "response").put("id", id).put("ok", false);
        response.putObject("error").put("message", Objects.requireNonNull(message));
        return response;
    }

    public static ObjectNode event(String name, ObjectNode data) {
        return JSON.createObjectNode().put("kind", "event")
                .put("name", Objects.requireNonNull(name))
                .set("data", Objects.requireNonNull(data));
    }

    public static String requireText(ObjectNode object, String field) {
        JsonNode value = object.path(field);
        if (!value.isTextual()) {
            throw new IllegalArgumentException("Expected a string for '" + field + "'");
        }
        return value.textValue();
    }

    public static ObjectNode requireObject(ObjectNode object, String field) {
        if (object.path(field) instanceof ObjectNode value) {
            return value;
        }
        throw new IllegalArgumentException("Expected an object for '" + field + "'");
    }
}
