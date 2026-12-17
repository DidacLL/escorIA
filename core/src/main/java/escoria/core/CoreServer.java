package escoria.core;

import java.net.ServerSocket;
import java.net.Socket;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;
import escoria.protocol.Response;

public class CoreServer {

    private final CoreEndpoints endpoints;
    private final int port;

    private ServerSocket socket;
    private Thread listener;

    private final Set<Socket> clients =
        ConcurrentHashMap.newKeySet();

    public CoreServer(Core core, int port) {
        this.endpoints = new CoreEndpoints(core);
        this.port = port;
    }

    public void start() {
        // Bind the server socket to the local interface.
        // Start the thread accepting connections.
    }

    public void stop() {
        // Close the server socket and connected client sockets.
        // Stop accepting and handling requests.
    }

    private void acceptConnections() {
        // Accept client connections.
        // Retain each client socket and handle it
        // independently on its own thread.
    }

    private void handleConnection(Socket client) {
        // Obtain the client's input and output streams.
        // While the connection remains open:
        //     Read a Request through LocalProtocol.
        //     Obtain a Response through endpoints.handle(request).
        //     Write the Response through LocalProtocol.
        // On disconnection, close and remove the client socket.
    }
}
