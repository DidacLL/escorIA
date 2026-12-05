package escoria.core;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.Level;
import java.util.logging.Logger;

import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;

/** Loopback endpoint for core requests. The launcher owns the lifetime of the listener. */
public final class CoreServer implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(CoreServer.class.getName());
    private final CoreRuntime core;
    private final ServerSocket listener;
    private final ConcurrentMap<Socket, Peer> clients = new ConcurrentHashMap<>();

    /** A slow frontend cannot hold up an accepted invocation or another frontend's notifications. */
    private record Peer(Socket socket, LocalProtocol protocol, ExecutorService writer) {
        Peer(Socket socket) throws IOException {
            this(socket, new LocalProtocol(socket), Executors.newSingleThreadExecutor(Thread.ofVirtual().factory()));
        }

        void send(ObjectNode message) {
            try {
                writer.execute(() -> {
                    try {
                        protocol.write(message);
                    } catch (IOException e) {
                        closeClient(socket);
                    }
                });
            } catch (RejectedExecutionException disconnected) {
                // The socket reader has already closed this attachment.
            }
        }
    }

    public CoreServer() throws IOException {
        this(new CoreRuntime());
    }

    CoreServer(CoreRuntime core) throws IOException {
        this.core = core;
        listener = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
    }

    public int port() {
        return listener.getLocalPort();
    }

    public void serve() throws IOException {
        while (!listener.isClosed()) {
            try {
                Socket socket = listener.accept();
                Thread.startVirtualThread(() -> read(socket));
            } catch (SocketException e) {
                if (!listener.isClosed()) throw e;
            }
        }
    }

    private void read(Socket socket) {
        try (socket) {
            var client = new Peer(socket);
            clients.put(socket, client);
            if (listener.isClosed()) return;
            ObjectNode message;
            while ((message = client.protocol().read()) != null) {
                ObjectNode request = message;
                Thread.startVirtualThread(() -> respond(client, request));
            }
        } catch (IOException e) {
            LOG.log(Level.FINE, "Frontend connection closed", e);
        } finally {
            var client = clients.remove(socket);
            if (client != null) client.writer().shutdownNow();
        }
    }

    private void respond(Peer client, ObjectNode request) {
        String id = null;
        try {
            id = requireText(request, "id");
            if (!"request".equals(requireText(request, "kind"))) {
                throw new IllegalArgumentException("Expected a request message");
            }
            var params = requireObject(request, "params");
            switch (requireText(request, "method")) {
                case "operation.list" -> client.send(LocalProtocol.success(id, core.list()));
                case "operation.invoke" -> {
                    var call = core.prepare(params);
                    var identity = JsonNodeFactory.instance.objectNode().put("executionId", UUID.randomUUID().toString());
                    // The submitted call still runs when the requesting frontend disconnects.
                    client.send(LocalProtocol.success(id, identity));
                    Thread.startVirtualThread(() -> {
                        try {
                            call.run();
                        } catch (Exception failure) {
                            LOG.log(Level.FINE, "Invocation failed: " + identity.get("executionId"), failure);
                        } finally {
                            notifyClients(LocalProtocol.event("execution.changed", identity));
                        }
                    });
                }
                default -> throw new IllegalArgumentException("Unknown method: " + request.get("method"));
            }
        } catch (IllegalArgumentException e) {
            client.send(LocalProtocol.failure(id, e.toString()));
        }
    }

    private void notifyClients(ObjectNode event) {
        clients.values().forEach(client -> client.send(event));
    }

    private static void closeClient(Socket socket) {
        try {
            socket.close();
        } catch (IOException e) {
            LOG.log(Level.FINE, "Closing frontend socket", e);
        }
    }

    @Override
    public void close() throws IOException {
        try {
            listener.close();
        } finally {
            clients.keySet().forEach(CoreServer::closeClient);
        }
    }
}
