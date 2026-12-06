package escoria.core;

import java.io.IOException;

/** Exposes the foundation's production loopback endpoint to the separate check process. */
public class CoreCheckServer {
    public static void main(String[] args) throws IOException {
        try (var server = new CoreServer()) {
            System.out.println(server.port());
            server.serve();
        }
    }
}
