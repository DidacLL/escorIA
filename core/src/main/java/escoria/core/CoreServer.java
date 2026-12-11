package escoria.core;

import com.fasterxml.jackson.databind.node.ObjectNode;
import escoria.protocol.LocalProtocol;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

import static com.fasterxml.jackson.databind.node.JsonNodeFactory.instance;
import static escoria.protocol.LocalProtocol.requireObject;
import static escoria.protocol.LocalProtocol.requireText;
import static java.util.concurrent.TimeUnit.SECONDS;

/** Loopback endpoint for core requests. The launcher owns discovery and process lifetime. */
public final class CoreServer implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(CoreServer.class.getName());
    private final Object lifetime = new Object();
    private final ConcurrentMap<Socket, Peer> clients = new ConcurrentHashMap<>();
    // Keep both sides of each socket on platform threads for large frames on Windows (JDK-8334574).
    private final ExecutorService ipc = Executors.newThreadPerTaskExecutor(Thread.ofPlatform().daemon().factory());
    private final ExecutorService executions = Executors.newVirtualThreadPerTaskExecutor();
    private final CoreRuntime core;
    private final ServerSocket listener;
    private volatile boolean stopping;
    private boolean closed;

    /** A slow frontend cannot hold up an accepted invocation or another frontend's notifications. */
    private record Peer(Socket socket, LocalProtocol protocol, ExecutorService writer) {
        Peer(Socket socket) throws IOException {
            this(socket, new LocalProtocol(socket), Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().factory()));
        }

        Future<?> send(ObjectNode message) {
            try {
                return writer.submit(() -> {
                    try {
                        protocol.write(message);
                    } catch (IOException e) {
                        closeClient(socket);
                        throw e;
                    }
                    return null;
                });
            } catch (RejectedExecutionException disconnected) {
                // The socket reader has already closed this attachment.
                return null;
            }
        }
    }

    public CoreServer() throws IOException {
        this(Files.createTempDirectory("escoria-core-"));
    }

    public CoreServer(Path applicationData) throws IOException {
        core = new CoreRuntime(applicationData, this::notifyClients);
        try {
            listener = new ServerSocket(0, 0, InetAddress.getLoopbackAddress());
        } catch (IOException | RuntimeException failure) {
            try {
                core.close();
            } catch (IOException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
    }

    public int port() {
        return listener.getLocalPort();
    }

    public void serve() throws IOException {
        while (!listener.isClosed()) {
            try {
                Socket socket = listener.accept();
                try {
                    ipc.execute(() -> read(socket));
                } catch (RejectedExecutionException stopping) {
                    closeClient(socket);
                }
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
                ipc.execute(() -> respond(client, request));
            }
        } catch (IOException | RejectedExecutionException e) {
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
            String method = requireText(request, "method");
            if (stopping && !"core.stop".equals(method)) {
                throw new IllegalArgumentException("Core is stopping");
            }
            switch (method) {
                case "operation.invoke" -> invoke(client, id, params);
                case "core.stop" -> stop(client, id);
                default -> client.send(LocalProtocol.success(id, core.request(method, params)));
            }
        } catch (IllegalArgumentException | IOException e) {
            client.send(LocalProtocol.failure(id, e.toString()));
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Core request failed", e);
            client.send(LocalProtocol.failure(id, e.toString()));
        }
    }

    private void invoke(Peer client, String id, ObjectNode params) throws IOException {
        var invocation = core.prepare(params);
        var identity = instance.objectNode().put("executionId", invocation.executionId());
        synchronized (lifetime) {
            if (stopping) throw new IllegalArgumentException("Core is stopping");
            // Queue the acknowledgement ahead of any notification this call produces.
            client.send(LocalProtocol.success(id, identity));
            executions.execute(invocation::run);
        }
    }

    private void stop(Peer client, String id) throws IOException {
        synchronized (lifetime) {
            if (stopping) throw new IllegalArgumentException("Core is already stopping");
            stopping = true;
        }

        try {
            var acknowledgement = client.send(LocalProtocol.success(id, instance.objectNode()));
            if (acknowledgement != null) acknowledgement.get(2, SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException failure) {
            LOG.log(Level.FINE, "Could not acknowledge stop to the frontend", failure);
        } finally {
            close();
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
        synchronized (lifetime) {
            if (closed) return;
            closed = true;
            stopping = true;
            try {
                listener.close();
            } finally {
                clients.keySet().forEach(CoreServer::closeClient);
                ipc.shutdown();
                executions.shutdownNow();
                core.close();
            }
        }
    }
}
