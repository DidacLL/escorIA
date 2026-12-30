package escoria.protocol;

import java.io.IOException;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import java.util.function.Function;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import static java.net.StandardProtocolFamily.UNIX;

/** Local single-instance frontend activation and graceful exit request. */
public final class FrontendActivation implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(FrontendActivation.class.getName());
    private static final byte DECLINED = 0;
    private static final byte ACCEPTED = 1;
    private static final byte AWAITING_EXIT_DECISION = 2;

    public enum Command {
        OPEN((byte) 0), EXIT((byte) 1), SETUP((byte) 2), SHOW_OPERATION((byte) 3);

        private final byte code;

        Command(byte code) {
            this.code = code;
        }

        static Command decode(byte code) throws IOException {
            return switch (code) {
                case 0 -> OPEN;
                case 1 -> EXIT;
                case 2 -> SETUP;
                case 3 -> SHOW_OPERATION;
                default -> throw new IOException("Unrecognized frontend activation command");
            };
        }
    }
    /** A navigation request carries the selected Operation's Java class across frontend processes. */
    public record Request(Command command, String operationClass) {
        public Request {
            java.util.Objects.requireNonNull(command);
            if (command == Command.SHOW_OPERATION) {
                if (operationClass == null || operationClass.isBlank()
                    || operationClass.getBytes(StandardCharsets.UTF_8).length > 65535) {
                    throw new IllegalArgumentException("Expected an Operation class name.");
                }
            } else if (operationClass != null) {
                throw new IllegalArgumentException("Only operation navigation takes a class name.");
            }
        }

        private void write(SocketChannel connection) throws IOException {
            writeByte(connection, command.code);
            if (operationClass != null) {
                byte[] name = operationClass.getBytes(StandardCharsets.UTF_8);
                ByteBuffer data = ByteBuffer.allocate(2 + name.length);
                data.putShort((short) name.length).put(name).flip();
                while (data.hasRemaining()) connection.write(data);
            }
        }

        private static Request read(SocketChannel connection) throws IOException {
            Command command = Command.decode(readByte(connection, true));
            if (command != Command.SHOW_OPERATION) return new Request(command, null);
            int length = Short.toUnsignedInt(readFully(connection, 2).getShort());
            String name = StandardCharsets.UTF_8.decode(readFully(connection, length)).toString();
            if (name.isBlank()) throw new IOException("Missing Operation class name.");
            return new Request(command, name);
        }
    }

    private final AtomicBoolean closed = new AtomicBoolean();
    private final Path endpoint;
    private final FileChannel lockChannel;
    private final FileLock lock;
    private final ServerSocketChannel server;
    private volatile SocketChannel active;

    private FrontendActivation(Path endpoint, FileChannel lockChannel, FileLock lock,
                                ServerSocketChannel server, Function<Request, CompletableFuture<Boolean>> activate, Runnable exitAccepted) {
        this.endpoint = endpoint;
        this.lockChannel = lockChannel;
        this.lock = lock;
        this.server = server;
        var thread = new Thread(() -> {
            while (server.isOpen()) {
                try (var connection = server.accept()) {
                    active = connection;
                    if (!server.isOpen()) break;
                    Request request = Request.read(connection);
                    boolean exit = request.command() == Command.EXIT;
                    boolean accepted;
                    try {
                        var decision = activate.apply(request);
                        if (exit) writeByte(connection, AWAITING_EXIT_DECISION);
                        accepted = Boolean.TRUE.equals(exit ? decision.get() : decision.get(5, TimeUnit.SECONDS));
                    } catch (RuntimeException | ExecutionException | TimeoutException failure) {
                        accepted = false;
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                    writeByte(connection, accepted ? ACCEPTED : DECLINED);
                    if (accepted && exit) {
                        try {
                            exitAccepted.run();
                            server.close();
                        } catch (RuntimeException failure) {
                            LOG.log(Level.WARNING, "Frontend exit failed", failure);
                            try {
                                close();
                            } catch (IOException cleanup) {
                                LOG.log(Level.WARNING, "Failed to close activation after exit failure", cleanup);
                            }
                        }
                        break;
                    }
                } catch (IOException failure) {
                    if (!server.isOpen()) break;
                } finally {
                    active = null;
                }
            }
        }, "frontend-activation");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * A non-null activation owns the endpoint for this instance. Null means that an existing
     * frontend accepted the activation. The lock prevents a concurrent start removing a live socket.
     */
    public static FrontendActivation open(Path activationDirectory, boolean exit,
                                          Function<Boolean, CompletableFuture<Boolean>> activate,
                                          Runnable exitAccepted) throws IOException, InterruptedException {
        return open(activationDirectory, exit ? Command.EXIT : Command.OPEN,
            command -> activate.apply(command == Command.EXIT), exitAccepted);
    }

    public static FrontendActivation open(Path activationDirectory, Command command,
                                          Function<Command, CompletableFuture<Boolean>> activate,
                                          Runnable exitAccepted) throws IOException, InterruptedException {
        return open(activationDirectory, new Request(command, null),
            request -> request.command() == Command.SHOW_OPERATION ? CompletableFuture.completedFuture(false)
                : activate.apply(request.command()), exitAccepted);
    }

    public static FrontendActivation open(Path activationDirectory, Request request,
                                          Function<Request, CompletableFuture<Boolean>> activate,
                                          Runnable exitAccepted) throws IOException, InterruptedException {
        boolean exit = request.command() == Command.EXIT;
        Path directory = activationDirectory.toAbsolutePath().normalize();
        Files.createDirectories(directory);
        Path endpoint = LocalProtocol.socketPath(directory);
        FileChannel lockChannel = FileChannel.open(directory.resolve("instance.lock"),
            StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock lock = null;
        ServerSocketChannel server = null;
        try {
            for (int attempt = 0; attempt < 50; attempt++) {
                try {
                    lock = lockChannel.tryLock();
                } catch (OverlappingFileLockException ignored) {
                    // Another frontend in this process is already listening (tests).
                }
                if (lock != null) {
                    Files.deleteIfExists(endpoint);
                    if (exit) {
                        lock.release();
                        lockChannel.close();
                        return null;
                    }
                    server = ServerSocketChannel.open(UNIX);
                    server.bind(UnixDomainSocketAddress.of(endpoint));
                    return new FrontendActivation(endpoint, lockChannel, lock, server, activate, exitAccepted);
                }
                boolean connected = false;
                try (var connection = SocketChannel.open(UnixDomainSocketAddress.of(endpoint))) {
                    connected = true;
                    request.write(connection);
                    byte reply = readByte(connection, true);
                    // A responsive frontend has begun processing the exit. It may now ask the
                    // owner to resolve unsaved changes without imposing a deadline on that choice.
                    if (exit && reply == AWAITING_EXIT_DECISION) reply = readByte(connection, false);
                    if (reply != ACCEPTED) throw new ActivationDeclined(request.command());
                    if (exit) awaitClosure(lockChannel);
                    lockChannel.close();
                    return null;
                } catch (ActivationDeclined | ExitIncomplete failure) {
                    throw failure;
                } catch (IOException starting) {
                    if (connected && exit) {
                        try (FileLock released = lockChannel.tryLock()) {
                            if (released != null) {
                                Files.deleteIfExists(endpoint);
                                lockChannel.close();
                                return null;
                            }
                        } catch (OverlappingFileLockException ignored) {
                            // Still held in-process.
                        }
                        throw starting;
                    }
                    Thread.sleep(100);
                }
            }
            throw new IOException("Existing frontend did not accept activation.");
        } catch (IOException | InterruptedException | RuntimeException failure) {
            try {
                if (server != null) server.close();
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            try {
                if (lock != null && lock.isValid()) {
                    try { Files.deleteIfExists(endpoint); }
                    finally { lock.release(); }
                }
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            } finally {
                try { lockChannel.close(); }
                catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            }
            throw failure;
        }
    }

    private static void writeByte(SocketChannel connection, byte value) throws IOException {
        var buffer = ByteBuffer.wrap(new byte[]{value});
        while (buffer.hasRemaining()) connection.write(buffer);
    }

    /** Bound ordinary activation reads, including a peer that connects but never sends a command. */
    private static byte readByte(SocketChannel connection, boolean bounded) throws IOException {
        var buffer = ByteBuffer.allocate(1);
        if (!bounded) {
            if (connection.read(buffer) != 1) throw new IOException("Frontend closed before acknowledging.");
            return buffer.get(0);
        }
        return readFully(connection, 1).get();
    }

    private static ByteBuffer readFully(SocketChannel connection, int size) throws IOException {
        var buffer = ByteBuffer.allocate(size);
        connection.configureBlocking(false);
        try (Selector selector = Selector.open()) {
            connection.register(selector, SelectionKey.OP_READ);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (buffer.hasRemaining()) {
                int count = connection.read(buffer);
                if (!buffer.hasRemaining()) break;
                if (count < 0) throw new IOException("Frontend closed before acknowledging.");
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0) throw new IOException("Frontend activation timed out.");
                selector.select(Math.max(1, TimeUnit.NANOSECONDS.toMillis(remaining)));
                selector.selectedKeys().clear();
            }
            return buffer.flip();
        } finally {
            if (connection.isOpen()) connection.configureBlocking(true);
        }
    }

    /** The exit confirmation may wait for the owner; after acceptance the instance must close. */
    private static void awaitClosure(FileChannel channel) throws IOException, InterruptedException {
        for (int attempt = 0; attempt < 100; attempt++) {
            try (FileLock released = channel.tryLock()) {
                if (released != null) return;
            } catch (OverlappingFileLockException ignored) {
                // In-process endpoint tests also exercise this path.
            }
            Thread.sleep(100);
        }
        throw new ExitIncomplete();
    }

    private static final class ExitIncomplete extends IOException {
        ExitIncomplete() {
            super("Frontend accepted exit but did not close.");
        }
    }

    public static final class ActivationDeclined extends IOException {
        ActivationDeclined(Command command) {
            super("Frontend declined the " + command.name().toLowerCase(java.util.Locale.ROOT) + " request.");
        }
    }

    @Override public void close() throws IOException {
        if (!closed.compareAndSet(false, true)) return;
        try {
            try {
                server.close();
            } finally {
                SocketChannel connection = active;
                if (connection != null) connection.close();
            }
        } finally {
            try {
                try { Files.deleteIfExists(endpoint); }
                finally { lock.release(); }
            } finally {
                lockChannel.close();
            }
        }
    }
}
