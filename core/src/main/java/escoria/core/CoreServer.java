package escoria.core;

import java.io.EOFException;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.StandardProtocolFamily;
import java.net.StandardSocketOptions;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;

/**
 * Local IPC server exposing {@link CoreEndpoints} to local frontends (Dashboard, Companion, tools).
 *
 * <p>Binds by default to an OS-native {@code AF_UNIX} socket scoped to the Core root directory
 * (no hardcoded TCP port, no Nagle delay, OS user-permission scoped). Each client connection runs
 * on its own platform thread and processes requests sequentially; disconnecting a client never
 * interrupts ongoing Runs in the Core.
 */
public class CoreServer {

    private static final Logger logger =
        Logger.getLogger(CoreServer.class.getName());

    private final CoreEndpoints endpoints;
    private final Core core;
    private final Path socketPath;
    private final int port;
    private final AtomicBoolean stopping = new AtomicBoolean();

    private ServerSocketChannel serverChannel;
    private Thread listener;

    private final Map<SocketChannel, Thread> clients =
        new ConcurrentHashMap<>();

    /** Creates an {@code AF_UNIX} server bound to the default socket for {@code core.getRoot()}. */
    public CoreServer(Core core) {
        this(core, LocalProtocol.socketPath(core.getRoot()));
    }

    /** Creates an {@code AF_UNIX} server bound to {@code socketPath}. */
    public CoreServer(Core core, Path socketPath) {
        this.core = Objects.requireNonNull(core, "core");
        this.socketPath = Objects.requireNonNull(socketPath, "socketPath").toAbsolutePath().normalize();
        this.port = -1;
        this.endpoints = new CoreEndpoints(core);
    }

    /** Creates a loopback TCP server bound to {@code port} (or ephemeral port when {@code 0}). */
    public CoreServer(Core core, int port) {
        if (port < 0) {
            throw new IllegalArgumentException("Port must be >= 0: " + port);
        }
        this.core = Objects.requireNonNull(core, "core");
        this.socketPath = null;
        this.port = port;
        this.endpoints = new CoreEndpoints(core);
    }

    /** Returns the bound {@code AF_UNIX} socket path, or {@code null} when bound via TCP port. */
    public Path getSocketPath() {
        return socketPath;
    }

    /** Returns the bound loopback TCP port, or {@code -1} when bound via {@code AF_UNIX}. */
    public int getPort() {
        if (socketPath != null) {
            return -1;
        }
        if (serverChannel != null) {
            try {
                if (serverChannel.getLocalAddress() instanceof InetSocketAddress addr) {
                    return addr.getPort();
                }
            } catch (IOException ignored) {
                // Fall back to configured port.
            }
        }
        return port;
    }

    /** Binds the IPC endpoint early so a duplicate Core fails before opening storage or resuming Runs. */
    public void bind() throws IOException {
        if (serverChannel != null) {
            return;
        }
        if (socketPath != null) {
            bindUnixSocket();
        } else {
            var ch = ServerSocketChannel.open(StandardProtocolFamily.INET);
            try {
                ch.bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), port));
                serverChannel = ch;
            } catch (IOException failure) {
                close(ch);
                throw failure;
            }
        }
    }

    private void bindUnixSocket() throws IOException {
        Path parent = socketPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        if (Files.exists(socketPath)) {
            if (isUnixEndpointAlive(socketPath)) {
                throw new BindException("escorIA Core is already running at " + socketPath);
            }
            // Stale socket file left behind by a previously killed process.
            Files.deleteIfExists(socketPath);
        }
        var ch = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
        try {
            ch.bind(UnixDomainSocketAddress.of(socketPath));
            serverChannel = ch;
        } catch (IOException failure) {
            close(ch);
            throw failure;
        }
    }

    private static boolean isUnixEndpointAlive(Path path) {
        try (var probe = SocketChannel.open(UnixDomainSocketAddress.of(path))) {
            return probe.isConnected();
        } catch (IOException notAlive) {
            return false;
        }
    }

    /** Starts accepting local IPC connections on a dedicated thread. */
    public void start() throws IOException {
        bind();

        listener = new Thread(this::acceptConnections, "core-server");
        listener.start();
    }

    /** Stops accepting connections, closes clients, awaits handlers, and removes any socket file. */
    public void stop() {
        if (serverChannel != null) {
            close(serverChannel);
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

        if (socketPath != null) {
            try {
                Files.deleteIfExists(socketPath);
            } catch (IOException ignored) {
                // Best-effort socket file cleanup.
            }
        }

        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private void acceptConnections() {
        while (serverChannel != null && serverChannel.isOpen()) {
            try {
                var client = serverChannel.accept();
                if (socketPath == null) {
                    try {
                        client.setOption(StandardSocketOptions.TCP_NODELAY, true);
                    } catch (IOException ignored) {
                        // Best-effort low-latency option on TCP fallback.
                    }
                }

                // Platform threads rather than virtual threads: Windows Java 25 tests in RESEARCH.md
                // observed virtual-thread socket workers stalling on large (16 MB) payloads.
                var worker = new Thread(
                    () -> handleConnection(client)
                );

                clients.put(client, worker);
                worker.start();

            } catch (ClosedChannelException closed) {
                break;
            } catch (IOException exception) {
                if (serverChannel.isOpen()) {
                    logger.log(
                        Level.WARNING,
                        "Cannot accept connection",
                        exception
                    );
                }
            }
        }
    }

    private void handleConnection(SocketChannel client) {
        try (client) {
            while (client.isOpen()) {
                var request = LocalProtocol.read(
                    client, Request.class
                );

                var response = endpoints.handle(request);

                if ("stop".equals(request.method()) && response.error() == null) {
                    // Send the identity before closing any client sockets.
                    LocalProtocol.write(client, response);
                    if (stopping.compareAndSet(false, true)) {
                        new Thread(core::stop, "core-stop").start();
                    }
                    return;
                }

                LocalProtocol.write(client, response);
            }

        } catch (EOFException | AsynchronousCloseException ignored) {
            // Client disconnected normally or server is stopping.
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
