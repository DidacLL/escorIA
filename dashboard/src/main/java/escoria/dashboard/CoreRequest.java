package escoria.dashboard;

import escoria.protocol.CoreClient;
import javafx.concurrent.Task;

/**
 * Creates background Dashboard requests to the Core.
 * Each task owns its client and connection.
 */
public final class CoreRequest {

    private CoreRequest() {}

    public static <T> Task<T> create(
        Request<T> request
    ) {
        return new Task<>() {
            @Override
            protected T call() throws Exception {
                var client = new CoreClient();
                client.connect();

                try {
                    return request.execute(client);
                } finally {
                    client.disconnect();
                }
            }
        };
    }

    @FunctionalInterface
    public interface Request<T> {
        T execute(CoreClient client) throws Exception;
    }
}
