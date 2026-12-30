package escoria.dashboard;

import escoria.protocol.CoreClient;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javafx.concurrent.Task;

/**
 * The Dashboard keeps interactive requests separate from potentially large inspection and
 * Routine Editor requests. Each worker uses a single persistent connection.
 */
public final class CoreRequest {
    private static final Object state = new Object();
    private static final Connection INTERACTIVE = new Connection("dashboard-core-interactive");
    private static final Connection INSPECTION = new Connection("dashboard-core-inspection");
    private static volatile long generation;
    private static volatile long endpointEpoch;
    private static volatile Path socketPath;

    private CoreRequest() {}

    private static final class Connection {
        final ExecutorService executor;
        CoreClient client;

        Connection(String threadName) {
            executor = Executors.newSingleThreadExecutor(runnable -> {
                var thread = new Thread(runnable, threadName);
                thread.setDaemon(true);
                return thread;
            });
        }
    }

    static void execute(Task<?> task) {
        Connection connection = task instanceof RequestTask<?> request ? request.connection : INTERACTIVE;
        connection.executor.execute(task);
    }

    /** Selects an explicit endpoint for subsequent connections. */
    static void useSocket(Path endpointSocket) {
        changeEndpoint(endpointSocket);
    }

    static void useDefault() {
        changeEndpoint(null);
    }

    private static void changeEndpoint(Path path) {
        resetConnections(path, true);
    }

    private static void resetConnections(Path path, boolean updateEndpoint) {
        CoreClient interactive;
        CoreClient inspection;
        synchronized (state) {
            if (updateEndpoint) socketPath = path;
            endpointEpoch++;
            generation++;
            interactive = detach(INTERACTIVE);
            inspection = detach(INSPECTION);
        }
        disconnect(interactive);
        disconnect(inspection);
    }

    static void connectClient(CoreClient standalone) throws IOException {
        connectClient(standalone, socketPath);
    }

    private static void connectClient(CoreClient standalone, Path path) throws IOException {
        if (path == null) standalone.connect();
        else standalone.connect(path);
    }

    private static CoreClient connectedClient(Connection connection, long expectedEpoch) throws IOException {
        Path endpoint;
        synchronized (state) {
            if (endpointEpoch != expectedEpoch) throw new IOException("Core connection changed");
            if (connection.client != null) return connection.client;
            endpoint = socketPath;
        }

        var next = new CoreClient();
        connectClient(next, endpoint);
        synchronized (state) {
            if (endpointEpoch == expectedEpoch) {
                connection.client = next;
                return next;
            }
        }
        disconnect(next);
        throw new IOException("Core connection changed");
    }

    /**
     * A failed channel or explicit reconnect invalidates incremental cursors on the frontend.
     * Failure on one connection does not interrupt an unrelated in-flight request.
     */
    static long connectionGeneration() {
        return generation;
    }

    public static <T> Task<T> create(Request<T> request) {
        return new RequestTask<>(INTERACTIVE, request);
    }

    /** Heavy inspection and all ordered Routine Editor requests use the independent worker. */
    static <T> Task<T> createInspection(Request<T> request) {
        return new RequestTask<>(INSPECTION, request);
    }

    private static final class RequestTask<T> extends Task<T> {
        final Connection connection;
        final Request<T> request;
        final long expectedEpoch = endpointEpoch;

        RequestTask(Connection connection, Request<T> request) {
            this.connection = connection;
            this.request = request;
        }

        @Override
        protected T call() throws Exception {
            CoreClient current = connectedClient(connection, expectedEpoch);
            try {
                T result = request.execute(current);
                if (endpointEpoch != expectedEpoch) throw new IOException("Core connection changed");
                return result;
            } catch (IOException failure) {
                dropConnection(current);
                throw failure;
            } catch (RuntimeException | Error failure) {
                if (!current.isConnected()) {
                    dropConnection(current);
                }
                throw failure;
            }
        }

        private void dropConnection(CoreClient current) {
            synchronized (state) {
                if (connection.client == current) {
                    detach(connection);
                    generation++;
                }
            }
            disconnect(current);
        }
    }

    /** Closes current channels and invalidates queued requests from the previous connection scope. */
    public static void close() {
        resetConnections(null, false);
    }

    private static CoreClient detach(Connection connection) {
        var previous = connection.client;
        connection.client = null;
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
