package escoria.core;

import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;

/**
 * Loopback TCP server exposing {@link CoreEndpoints} to local frontends (Dashboard, Companion).
 *
 * <p>Binds exclusively to {@link InetAddress#getLoopbackAddress()} on {@link LocalProtocol#PORT}.
 * Each client connection runs on its own platform thread and processes requests sequentially;
 * disconnecting a client never interrupts ongoing Runs in the Core.
 */
public class CoreServer {

    private static final Logger logger =
        Logger.getLogger(CoreServer.class.getName());

    private final CoreEndpoints endpoints;
    private final Core core;
    private final int port;
    private final java.util.concurrent.atomic.AtomicBoolean stopping =
        new java.util.concurrent.atomic.AtomicBoolean();

    private ServerSocket socket;
    private Thread listener;

    private final Map<Socket, Thread> clients =
        new ConcurrentHashMap<>();

    public CoreServer(Core core) {
        this(core, LocalProtocol.PORT);
    }

    /** Creates a loopback TCP server bound to {@code port} (or ephemeral port when {@code 0}). */
    public CoreServer(Core core, int port) {
        this.core = core;
        this.port = port;
        this.endpoints = new CoreEndpoints(core);
    }

    /** Returns the bound loopback port, or the configured port before {@link #bind()}. */
    public int getPort() {
        return socket != null ? socket.getLocalPort() : port;
    }

    /** Binds loopback TCP early so a duplicate Core fails before opening storage or resuming Runs. */
    public void bind() throws IOException {
        if (socket == null) {
            socket = new ServerSocket(
                port,
                0,
                InetAddress.getLoopbackAddress()
            );
        }
    }

    /** Starts accepting loopback TCP connections on a dedicated thread. */
    public void start() throws IOException {
        bind();

        listener = new Thread(this::acceptConnections, "core-server");
        listener.start();
    }

    /** Stops accepting connections, closes clients and awaits their request handlers. */
    public void stop() {
        if (socket != null) {
            close(socket);
        }

        boolean interrupted = false;

        if (listener != null) {
            while (true) {
                try {
                    listener.join();
                    break;
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }

        var activeWorkers = List.copyOf(clients.values());
        clients.keySet().forEach(this::close);

        for (Thread worker : activeWorkers) {
            while (true) {
                try {
                    worker.join();
                    break;
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void acceptConnections() {
        while (!socket.isClosed()) {
            try {
                var client = socket.accept();

                // Platform threads rather than virtual threads: Windows Java 25 tests in RESEARCH.md
                // observed virtual-thread socket workers stalling on large (16 MB) payloads.
                var worker = new Thread(
                    () -> handleConnection(client)
                );

                clients.put(client, worker);
                worker.start();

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

                if ("stop".equals(request.method()) && response.error() == null) {
                    // Send the identity before closing any client sockets.
                    LocalProtocol.write(output, response);
                    if (stopping.compareAndSet(false, true)) {
                        new Thread(core::stop, "core-stop").start();
                    }
                    return;
                }

                LocalProtocol.write(output, response);
            }

        } catch (EOFException ignored) {
            // Client disconnected normally.
        } catch (IOException | RuntimeException exception) {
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
