package escoria.core;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;

public class CoreServer {

    private static final Logger logger =
        Logger.getLogger(CoreServer.class.getName());

    private final CoreEndpoints endpoints;

    private ServerSocket socket;
    private Thread listener;

    private final Set<Socket> clients =
        ConcurrentHashMap.newKeySet();

    public CoreServer(Core core) {
        this.endpoints = new CoreEndpoints(core);
    }

    public void start() throws IOException {
        socket = new ServerSocket(
            LocalProtocol.PORT,
            0,
            InetAddress.getLoopbackAddress()
        );

        listener = new Thread(this::acceptConnections);
        listener.start();
    }

    public void stop() {
        close(socket);

        try {
            listener.join();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }

        clients.forEach(this::close);
    }

    private void acceptConnections() {
        while (!socket.isClosed()) {
            try {
                var client = socket.accept();

                clients.add(client);

                Thread.startVirtualThread(
                    () -> handleConnection(client)
                );

            } catch (IOException exception) {
                if (!socket.isClosed()) {
                    logger.log(
                        Level.WARNING,
                        "Cannot accept connection",
                        exception
                    );
                }
            }
        }
    }

    private void handleConnection(Socket client) {
        try (client) {
            var input = client.getInputStream();
            var output = client.getOutputStream();

            while (!client.isClosed()) {
                var request = LocalProtocol.read(
                    input, Request.class
                );

                var response = endpoints.handle(request);

                LocalProtocol.write(output, response);
            }

        } catch (EOFException ignored) {
            // Client disconnected.
        } catch (IOException exception) {
            logger.log(
                Level.FINE,
                "Connection ended",
                exception
            );
        } finally {
            clients.remove(client);
        }
    }

    private void close(AutoCloseable resource) {
        try {
            resource.close();
        } catch (Exception exception) {
            logger.log(
                Level.WARNING,
                "Cannot close connection",
                exception
            );
        }
    }
}
