package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import javafx.concurrent.Task;

/**
 * Runs background Dashboard requests over a shared persistent {@link CoreClient}.
 *
 * <p>Reusing one local {@code AF_UNIX} IPC connection avoids per-poll socket and thread churn
 * during fast observation. Connects by default to {@link LocalProtocol#defaultSocketPath()};
 * tests may redirect to an isolated socket path via {@link #useSocket(Path)}. On any
 * {@link IOException}, the broken connection is closed so the next call reconnects automatically
 * once Core is reachable again.
 */
public final class CoreRequest {

    private static final AtomicInteger THREAD_COUNTER = new AtomicInteger(1);
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        var thread = new Thread(runnable, "dashboard-core-request-" + THREAD_COUNTER.getAndIncrement());
        thread.setDaemon(true);
        return thread;
    });
    private static final CoreClient client = new CoreClient();
    private static volatile boolean connected;
    private static volatile Path socketPath;

    private CoreRequest() {}

    /** Runs a {@link CoreRequest} task on the shared daemon worker pool. */
    static void execute(Task<?> task) {
        EXECUTOR.execute(task);
    }

    /** Selects an explicit {@code AF_UNIX} socket path for subsequent connections. */
    static void useSocket(Path endpointSocket) {
        close();
        socketPath = endpointSocket;
    }

    /** Restores default {@code AF_UNIX} endpoint resolution from {@link LocalProtocol#defaultSocketPath()}. */
    static void useDefault() {
        close();
        socketPath = null;
    }

    /** Connects a fresh standalone {@link CoreClient} using the currently active endpoint configuration. */
    static void connectClient(CoreClient standalone) throws IOException {
        Path currentSocket = socketPath;
        if (currentSocket != null) {
            standalone.connect(currentSocket);
        } else {
            standalone.connect();
        }
    }

    public static <T> Task<T> create(
        Request<T> request
    ) {
        return new Task<>() {
            @Override
            protected T call() throws Exception {
                synchronized (client) {
                    if (!connected) {
                        connectClient(client);
                        connected = true;
                    }

                    try {
                        return request.execute(client);
                    } catch (IOException failure) {
                        close();
                        throw failure;
                    }
                }
            }
        };
    }

    /**
     * Closes the shared IPC channel without waiting on the request lock so window shutdown
     * never blocks the JavaFX Application Thread and any in-flight read unblocks immediately.
     */
    public static void close() {
        connected = false;
        try {
            client.disconnect();
        } catch (IOException ignored) {
            // Connection is already broken or closing.
        }
    }

    @FunctionalInterface
    public interface Request<T> {
        T execute(CoreClient client) throws Exception;
    }
}
