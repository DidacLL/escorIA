package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.protocol.LocalProtocol;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;

/** One dashboard attachment. Events arrive on the reader thread; UI consumers dispatch to JavaFX. */
public final class CoreClient implements AutoCloseable {
    private final Socket socket;
    private final LocalProtocol connection;
    private final ConcurrentMap<String, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();

    public CoreClient(int port, Consumer<ObjectNode> onEvent) throws IOException {
        socket = new Socket(InetAddress.getLoopbackAddress(), port);
        try {
            connection = new LocalProtocol(socket);
            Thread.ofVirtual().name("core-client-reader").start(() -> readReplies(onEvent));
        } catch (IOException | RuntimeException e) {
            socket.close();
            throw e;
        }
    }

    /** The caller can freely overlap requests. Neither socket writes nor waits occupy the UI thread. */
    public CompletableFuture<JsonNode> request(String method, ObjectNode params) {
        String id = UUID.randomUUID().toString();
        ObjectNode message = LocalProtocol.request(id, method, params.deepCopy());
        var reply = new CompletableFuture<JsonNode>();
        pending.put(id, reply);
        Thread.startVirtualThread(() -> {
            try {
                connection.write(message);
            } catch (IOException e) {
                disconnect(e);
            }
        });
        return reply;
    }

    private void readReplies(Consumer<ObjectNode> onEvent) {
        try {
            ObjectNode message;
            while ((message = connection.read()) != null) {
                switch (requireText(message, "kind")) {
                    case "event" -> onEvent.accept(message);
                    case "response" -> receive(message);
                    default -> throw new IOException("Unexpected core message: " + message.get("kind"));
                }
            }
            throw new EOFException("Core disconnected");
        } catch (IOException | RuntimeException e) {
            disconnect(e);
        }
    }

    private void receive(ObjectNode response) throws IOException {
        var id = requireText(response, "id");
        var reply = pending.get(id);
        if (reply == null) throw new IOException("Unknown response ID: " + id);
        if (!response.path("ok").isBoolean()) throw new IOException("Expected a boolean response status");

        if (response.get("ok").booleanValue()) {
            reply.complete(response.required("result"));
        } else {
            reply.completeExceptionally(new IOException(requireText(requireObject(response, "error"), "message")));
        }
        pending.remove(id, reply);
    }

    private void disconnect(Exception cause) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // Complete every outstanding request with the original connection failure.
        }
        pending.forEach((id, reply) -> {
            if (pending.remove(id, reply)) reply.completeExceptionally(cause);
        });
    }

    @Override
    public void close() {
        disconnect(new EOFException("Dashboard connection closed"));
    }
}
