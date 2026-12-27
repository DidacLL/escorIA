package escoria.dashboard;

import escoria.protocol.CoreClient;
import escoria.protocol.LocalProtocol;

import java.io.IOException;

import javafx.concurrent.Task;

/**
 * Runs background Dashboard requests over a shared persistent {@link CoreClient}.
 *
 * <p>Reusing one loopback TCP connection avoids per-poll socket and thread churn during fast
 * observation. On any {@link IOException}, the broken socket is closed so the next call
 * reconnects automatically once the Core is reachable again.
 */
public final class CoreRequest {

    private static final CoreClient client = new CoreClient();
    private static volatile boolean connected;
    private static volatile int port = LocalProtocol.PORT;

    private CoreRequest() {}

    /** Selects another loopback endpoint for subsequent connections. */
    static void usePort(int endpointPort) {
        close();
        port = endpointPort;
    }

    public static <T> Task<T> create(
        Request<T> request
    ) {
        return new Task<>() {
            @Override
            protected T call() throws Exception {
                synchronized (client) {
                    if (!connected) {
                        client.connect(port);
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
     * Closes the shared loopback socket without waiting on the request lock so window shutdown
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
