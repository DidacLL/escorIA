package escoria.dashboard;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.protocol.CoreEndpoint;
import escoria.protocol.LocalProtocol;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;
import static java.util.concurrent.TimeUnit.MILLISECONDS;

/** One dashboard attachment. Events arrive on the reader thread; UI consumers dispatch to JavaFX. */
public final class CoreClient implements AutoCloseable {
    private static final int CONNECT_MILLIS = 1000;
    private static final long LAUNCH_RETRY_NANOS = Duration.ofSeconds(1).toNanos();
    private static final Duration STARTUP_TIMEOUT = Duration.ofSeconds(30);
    private final Socket socket;
    private final LocalProtocol connection;
    // A concurrent virtual reader and writer can stall on a large Windows socket frame (JDK-8334574).
    private final ExecutorService writer = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().factory());
    private final ConcurrentMap<String, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    private final AtomicReference<Exception> connectionFailure = new AtomicReference<>();
    private final CompletableFuture<Exception> disconnected = new CompletableFuture<>();

    public CoreClient(int port, Consumer<ObjectNode> onEvent) throws IOException {
        Objects.requireNonNull(onEvent);
        socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_MILLIS);
            connection = new LocalProtocol(socket);
            Thread.ofPlatform().daemon().name("core-client-reader").start(() -> readReplies(onEvent));
        } catch (IOException | RuntimeException e) {
            writer.shutdownNow();
            try {
                socket.close();
            } catch (IOException closeFailure) {
                e.addSuppressed(closeFailure);
            }
            throw e;
        }
    }

    /** Reads the descriptor and confirms that the listener answers the core protocol. Call off the UI thread. */
    public static CoreClient attach(Path applicationData, Consumer<ObjectNode> onEvent)
            throws IOException, InterruptedException {
        int port = CoreEndpoint.readPort(applicationData);
        var client = new CoreClient(port, onEvent);
        try {
            var listing = client.request("operation.list", instance.objectNode()).get(CONNECT_MILLIS, MILLISECONDS);
            if (!listing.path("operations").isArray() || !listing.path("families").isArray()) {
                throw new IOException("Invalid Operation listing from the core at port " + port);
            }
            return client;
        } catch (ExecutionException | TimeoutException e) {
            client.close();
            throw new IOException("Core at loopback port " + port + " did not answer operation.list", e);
        } catch (IOException | InterruptedException | RuntimeException e) {
            client.close();
            throw e;
        }
    }

    /** Attaches to the resident core or starts the known sibling launcher. Call off the UI thread. */
    public static CoreClient attachOrLaunch(Path applicationData, Path coreLauncher, Consumer<ObjectNode> onEvent)
            throws IOException, InterruptedException {
        IOException connectionError;
        try {
            return attach(applicationData, onEvent);
        } catch (IOException e) {
            connectionError = e;
        }

        Process process = launch(applicationData, coreLauncher, connectionError);
        long started = System.nanoTime();
        long lastLaunch = started;
        do {
            try {
                return attach(applicationData, onEvent);
            } catch (IOException e) {
                connectionError = e;
            }
            if (!process.isAlive()) {
                int status = process.exitValue();
                if (status != 0) {
                    throw new IOException("Core launcher exited with status " + status, connectionError);
                }
                // A competing launcher can exit while the lock holder is finishing a stop.
                if (System.nanoTime() - lastLaunch >= LAUNCH_RETRY_NANOS) {
                    process = launch(applicationData, coreLauncher, connectionError);
                    lastLaunch = System.nanoTime();
                }
            }
            Thread.sleep(100);
        } while (System.nanoTime() - started < STARTUP_TIMEOUT.toNanos());
        throw new IOException("Could not attach to the core after " + STARTUP_TIMEOUT.toSeconds() + " seconds",
                connectionError);
    }

    private static Process launch(Path applicationData, Path coreLauncher, IOException connectionError)
            throws IOException {
        try {
            return new ProcessBuilder(coreLauncher.toAbsolutePath().toString(),
                    "--data-dir", applicationData.toAbsolutePath().toString())
                    .redirectInput(ProcessBuilder.Redirect.INHERIT)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.INHERIT)
                    .start();
        } catch (IOException failure) {
            failure.addSuppressed(connectionError);
            throw failure;
        }
    }

    /** The caller can freely overlap requests. Neither socket writes nor waits occupy the UI thread. */
    public CompletableFuture<JsonNode> request(String method, ObjectNode params) {
        String id = UUID.randomUUID().toString();
        ObjectNode message = LocalProtocol.request(id, method, params.deepCopy());
        var reply = new CompletableFuture<JsonNode>();
        pending.put(id, reply);
        var failure = connectionFailure.get();
        if (failure != null) {
            pending.remove(id, reply);
            reply.completeExceptionally(failure);
            return reply;
        }
        try {
            writer.execute(() -> {
                try {
                    connection.write(message);
                } catch (IOException e) {
                    disconnect(e);
                }
            });
        } catch (RejectedExecutionException closed) {
            pending.remove(id, reply);
            reply.completeExceptionally(connectionFailure.get());
        }
        return reply;
    }

    /** Completes on detach or failure, including when no request is outstanding. */
    public CompletionStage<Exception> disconnected() {
        return disconnected.minimalCompletionStage();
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
            var result = response.required("result");
            if (pending.remove(id, reply)) reply.complete(result);
        } else {
            var failure = new IOException(requireText(requireObject(response, "error"), "message"));
            if (pending.remove(id, reply)) reply.completeExceptionally(failure);
        }
    }

    private void disconnect(Exception cause) {
        if (!connectionFailure.compareAndSet(null, cause)) return;
        try {
            socket.close();
        } catch (IOException ignored) {
            // Complete every outstanding request with the original connection failure.
        }
        writer.shutdownNow();
        pending.forEach((id, reply) -> {
            if (pending.remove(id, reply)) reply.completeExceptionally(cause);
        });
        disconnected.complete(cause);
    }

    @Override
    public void close() {
        disconnect(new EOFException("Dashboard connection closed"));
    }
}
