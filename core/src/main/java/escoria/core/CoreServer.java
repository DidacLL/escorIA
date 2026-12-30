package escoria.core;

import java.io.EOFException;
import java.io.IOException;
import java.net.BindException;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.channels.AsynchronousCloseException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.NoSuchFileException;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import escoria.protocol.LocalProtocol;
import escoria.protocol.Request;

/**
 * Local IPC server exposing {@link CoreEndpoints} to local frontends (Dashboard, Companion, tools).
 *
 * <p>Binds exclusively to an OS-native {@code AF_UNIX} socket scoped to the Core root directory
 * (no TCP port, no Nagle delay, OS user-permission scoped). Each client connection runs on its own
 * platform thread and processes requests sequentially; disconnecting a client never interrupts
 * ongoing Runs in the Core.
 */
public class CoreServer {

    private static final Logger logger =
        Logger.getLogger(CoreServer.class.getName());

    private final CoreEndpoints endpoints;
    private final Core core;
    private final Path socketPath;
    private final AtomicBoolean stopping = new AtomicBoolean();

    private FileChannel socketLockChannel;
    private FileLock socketLock;
    private volatile ServerSocketChannel serverChannel;
    private Thread listener;
    private boolean connectionsDrained;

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
        this.endpoints = new CoreEndpoints(core);
    }

    /** Returns the bound {@code AF_UNIX} socket path. */
    public Path getSocketPath() {
        return socketPath;
    }

    /** Binds the {@code AF_UNIX} socket early so a duplicate Core fails before opening storage or resuming Runs. */
    public void bind() throws IOException {
        if (serverChannel != null) {
            return;
        }
        Path parent = socketPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        // A lock adjacent to the socket serializes stale-socket inspection and binding.
        // Leave the lock file in place: deleting it while another process opens it splits ownership.
        socketLockChannel = FileChannel.open(
            lockPath(socketPath),
            StandardOpenOption.CREATE, StandardOpenOption.WRITE
        );
        try {
            try {
                socketLock = socketLockChannel.tryLock();
            } catch (OverlappingFileLockException alreadyOwned) {
                throw new BindException("escorIA Core is already running at " + socketPath);
            }
            if (socketLock == null) {
                throw new BindException("escorIA Core is already running at " + socketPath);
            }
            if (Files.exists(socketPath)) {
                if (isUnixEndpointAlive(socketPath)) {
                    throw new BindException("escorIA Core is already running at " + socketPath);
                }
                // Stale socket file left behind by a previously killed process.
                Files.deleteIfExists(socketPath);
            }
            var address = UnixDomainSocketAddress.of(socketPath);
            var ch = ServerSocketChannel.open(StandardProtocolFamily.UNIX);
            try {
                ch.bind(address);
                serverChannel = ch;
            } catch (IOException | RuntimeException | Error failure) {
                close(ch);
                throw failure;
            }
        } catch (IOException | RuntimeException | Error failure) {
            releaseSocketLock();
            throw failure;
        }
    }

    private static Path lockPath(Path socketPath) {
        return socketPath.resolveSibling(socketPath.getFileName() + ".lock");
    }

    /** Indicates whether another Core owns (or may still own) this endpoint. */
    public static boolean isEndpointOwned(Path socketPath) {
        Path path = lockPath(socketPath.toAbsolutePath().normalize());
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            try (FileLock lock = channel.tryLock()) {
                return lock == null;
            } catch (OverlappingFileLockException owned) {
                return true;
            }
        } catch (NoSuchFileException absent) {
            return false;
        } catch (IOException uncertain) {
            return true;
        }
    }

    private void releaseSocketLock() {
        if (socketLock != null) {
            close(socketLock);
            socketLock = null;
        }
        if (socketLockChannel != null) {
            close(socketLockChannel);
            socketLockChannel = null;
        }
    }

    private static boolean isUnixEndpointAlive(Path path) {
        try (var probe = SocketChannel.open(UnixDomainSocketAddress.of(path))) {
            return probe.isConnected();
        } catch (IOException notAlive) {
            return false;
        }
    }

    /** Starts accepting local {@code AF_UNIX} connections on a dedicated thread. */
    public void start() throws IOException {
        bind();

        listener = new Thread(this::acceptConnections, "core-server");
        listener.start();
    }

    void stopAccepting() {
        if (serverChannel != null) {
            close(serverChannel);
        }
    }

    /** Stops accepting frontend requests and gives existing handlers time to terminate. */
    void drainConnections() {
        if (serverChannel == null || connectionsDrained) {
            return;
        }
        stopAccepting();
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
        activeWorkers.forEach(Thread::interrupt);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        for (Thread worker : activeWorkers) {
            while (worker.isAlive()) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) {
                    logger.warning("Core stopped waiting for an active IPC handler");
                    break;
                }
                try {
                    worker.join(Math.max(1, remaining / 1_000_000L));
                } catch (InterruptedException exception) {
                    interrupted = true;
                }
            }
        }

        connectionsDrained = true;
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Stops IPC and releases the socket path when Core has finished shutting down. */
    public void stop() {
        if (serverChannel == null) {
            return;
        }
        drainConnections();
        try {
            Files.deleteIfExists(socketPath);
        } catch (IOException ignored) {
            // Best-effort socket file cleanup.
        } finally {
            serverChannel = null;
            releaseSocketLock();
        }
    }

    private void acceptConnections() {
        while (serverChannel != null && serverChannel.isOpen()) {
            try {
                var client = serverChannel.accept();

                // Platform threads rather than virtual threads: Windows Java 25 tests in RESEARCH.md
                // observed virtual-thread socket workers stalling on large (16 MB) payloads.
                var worker = new Thread(
                    () -> handleConnection(client)
                );
                worker.setDaemon(true);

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

                if (Request.STOP.equals(request.method()) && response.error() == null) {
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
