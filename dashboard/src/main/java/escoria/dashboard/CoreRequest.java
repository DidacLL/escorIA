package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.concurrent.Task;

/** Runs Dashboard requests sequentially over a persistent local Core connection. */
public final class CoreRequest {
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(runnable -> {
        var thread = new Thread(runnable, "dashboard-core-request");
        thread.setDaemon(true);
        return thread;
    });
    private static final Object state = new Object();
    private static CoreClient client;
    private static volatile long generation;
    private static volatile Path socketPath;

    private CoreRequest() {}

    static void execute(Task<?> task) {
        EXECUTOR.execute(task);
    }

    /** Selects an explicit endpoint for subsequent connections. */
    static void useSocket(Path endpointSocket) {
        changeEndpoint(endpointSocket);
    }

    static void useDefault() {
        changeEndpoint(null);
    }

    private static void changeEndpoint(Path path) {
        CoreClient previous;
        synchronized (state) {
            socketPath = path;
            previous = detach();
        }
        disconnect(previous);
    }

    static void connectClient(CoreClient standalone) throws IOException {
        connectClient(standalone, socketPath);
    }

    private static void connectClient(CoreClient standalone, Path path) throws IOException {
        if (path == null) standalone.connect();
        else standalone.connect(path);
    }

    private static CoreClient connectedClient() throws IOException {
        long expected;
        Path endpoint;
        synchronized (state) {
            if (client != null) return client;
            expected = generation;
            endpoint = socketPath;
        }

        var next = new CoreClient();
        connectClient(next, endpoint);
        synchronized (state) {
            if (generation == expected) {
                client = next;
                return next;
            }
        }
        disconnect(next);
        throw new IOException("Core connection changed");
    }

    /** Identifies the current connection for incremental observers. */
    static long connectionGeneration() {
        return generation;
    }

    public static <T> Task<T> create(Request<T> request) {
        return new Task<>() {
            @Override
            protected T call() throws Exception {
                CoreClient current = connectedClient();
                try {
                    return request.execute(current);
                } catch (IOException failure) {
                    synchronized (state) {
                        if (client == current) detach();
                    }
                    disconnect(current);
                    throw failure;
                }
            }
        };
    }

    /** Closes the current IPC channel without blocking on the in-flight request. */
    public static void close() {
        CoreClient previous;
        synchronized (state) {
            previous = detach();
        }
        disconnect(previous);
    }

    private static CoreClient detach() {
        var previous = client;
        client = null;
        generation++;
        return previous;
    }

    private static void disconnect(CoreClient previous) {
        if (previous != null) {
            try {
                previous.disconnect();
            } catch (IOException ignored) {
                // Already disconnected.
            }
        }
    }

    @FunctionalInterface
    public interface Request<T> {
        T execute(CoreClient client) throws Exception;
    }
}
